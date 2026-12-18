package com.example.coffeeshop.ordering.application;

import com.example.coffeeshop.menu.application.ComboOfferSnapshot;
import com.example.coffeeshop.menu.application.MenuCatalog;
import com.example.coffeeshop.menu.application.MenuItemSnapshot;
import com.example.coffeeshop.ordering.api.CreateOrderRequest;
import com.example.coffeeshop.ordering.api.OrderItemRequest;
import com.example.coffeeshop.ordering.api.OrderResponse;
import com.example.coffeeshop.ordering.domain.OrderEntity;
import com.example.coffeeshop.ordering.domain.OrderLineEntity;
import com.example.coffeeshop.ordering.domain.OrderStatus;
import com.example.coffeeshop.ordering.idempotency.IdempotencyRecordEntity;
import com.example.coffeeshop.ordering.idempotency.IdempotencyService;
import com.example.coffeeshop.ordering.repository.OrderRepository;
import com.example.coffeeshop.shared.error.ApiException;
import com.example.coffeeshop.shared.error.ErrorCodes;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OrderService {

    private final MenuCatalog menuCatalog;
    private final PricingCalculator pricingCalculator;
    private final OrderRepository orderRepository;
    private final IdempotencyService idempotencyService;
    private final OrderMapper orderMapper;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public OrderService(MenuCatalog menuCatalog, PricingCalculator pricingCalculator,
                        OrderRepository orderRepository, IdempotencyService idempotencyService,
                        OrderMapper orderMapper, JdbcTemplate jdbcTemplate, Clock clock,
                        PlatformTransactionManager transactionManager) {
        this.menuCatalog = menuCatalog;
        this.pricingCalculator = pricingCalculator;
        this.orderRepository = orderRepository;
        this.idempotencyService = idempotencyService;
        this.orderMapper = orderMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public OrderResponse createOrder(CreateOrderRequest request, String idempotencyKey) {
        idempotencyService.validateKey(idempotencyKey);
        String customerName = request.getCustomerName() == null ? "" : request.getCustomerName().trim();
        if (customerName.isEmpty() || request.getItems() == null || request.getItems().isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_ERROR, "Request validation failed.");
        }

        String requestHash = RequestFingerprint.createOrder(customerName, request.getItems());
        Optional<IdempotencyRecordEntity> existing =
                idempotencyService.find(IdempotencyService.SCOPE_CREATE_ORDER, idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), requestHash);
        }

        try {
            return transactionTemplate.execute(status -> createInTransaction(request, customerName,
                    idempotencyKey, requestHash));
        } catch (DataIntegrityViolationException exception) {
            Optional<IdempotencyRecordEntity> winner =
                    idempotencyService.find(IdempotencyService.SCOPE_CREATE_ORDER, idempotencyKey);
            if (winner.isPresent()) {
                return replay(winner.get(), requestHash);
            }
            throw exception;
        }
    }

    private OrderResponse createInTransaction(CreateOrderRequest request, String customerName,
                                              String idempotencyKey, String requestHash) {
        Set<String> itemIds = new LinkedHashSet<String>();
        Set<String> seen = new HashSet<String>();
        for (OrderItemRequest line : request.getItems()) {
            String itemId = line.getItemId();
            if (itemId == null || itemId.trim().isEmpty()) {
                throw ApiException.badRequest(ErrorCodes.VALIDATION_ERROR, "Request validation failed.");
            }
            if (line.getQuantity() == null || line.getQuantity() < 1 || line.getQuantity() > 20) {
                throw ApiException.badRequest(ErrorCodes.VALIDATION_ERROR, "Request validation failed.");
            }
            if (!seen.add(itemId)) {
                Map<String, Object> details = new LinkedHashMap<String, Object>();
                details.put("itemId", itemId);
                throw ApiException.unprocessable(ErrorCodes.DUPLICATE_ITEM,
                        "Each item may appear only once in an order.", details);
            }
            itemIds.add(itemId);
        }

        Map<String, MenuItemSnapshot> items = menuCatalog.findItems(itemIds);
        for (OrderItemRequest line : request.getItems()) {
            MenuItemSnapshot item = items.get(line.getItemId());
            if (item == null) {
                Map<String, Object> details = new LinkedHashMap<String, Object>();
                details.put("itemId", line.getItemId());
                throw ApiException.unprocessable(ErrorCodes.ITEM_NOT_FOUND,
                        "One or more requested items are not available.", details);
            }
            if (item.getAvailableStock() < line.getQuantity()) {
                throw ApiException.conflict(ErrorCodes.INSUFFICIENT_STOCK,
                        "Requested quantity is not available.", null);
            }
        }

        List<ComboOfferSnapshot> offers = menuCatalog.activeOffers();
        PriceBreakdown pricing = pricingCalculator.calculate(request.getItems(), items, offers);
        Instant now = Instant.now(clock);
        Long nextOrderNumber = jdbcTemplate.queryForObject("SELECT NEXT VALUE FOR order_number_seq", Long.class);
        if (nextOrderNumber == null) {
            throw new IllegalStateException("Order number sequence returned no value");
        }

        String orderId = UUID.randomUUID().toString();
        OrderEntity order = new OrderEntity(orderId, "C-" + nextOrderNumber, customerName,
                OrderStatus.PENDING_PAYMENT, menuCatalog.currency(), pricing.getSubtotalMinor(),
                pricing.getDiscountMinor(), pricing.getTotalMinor(), now);
        for (PricedLine pricedLine : pricing.getLines()) {
            order.addLine(new OrderLineEntity(pricedLine.getItemId(), pricedLine.getName(),
                    pricedLine.getUnitPriceMinor(), pricedLine.getQuantity(), pricedLine.getLineTotalMinor()));
        }
        orderRepository.saveAndFlush(order);

        OrderResponse response = orderMapper.toOrderResponse(order);
        idempotencyService.save(IdempotencyService.SCOPE_CREATE_ORDER, idempotencyKey, requestHash, 201,
                response, order.getId(), now);
        return response;
    }

    private OrderResponse replay(IdempotencyRecordEntity record, String requestHash) {
        idempotencyService.assertSameRequest(record, requestHash);
        return idempotencyService.readResponse(record, OrderResponse.class);
    }
}
