package com.example.coffeeshop.ordering.application;

import com.example.coffeeshop.menu.application.InventoryService;
import com.example.coffeeshop.ordering.api.MockPaymentRequest;
import com.example.coffeeshop.ordering.api.PaymentOutcome;
import com.example.coffeeshop.ordering.api.PaymentResultOutcome;
import com.example.coffeeshop.ordering.api.PaymentResultResponse;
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
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PaymentService {

    private final OrderRepository orderRepository;
    private final InventoryService inventoryService;
    private final IdempotencyService idempotencyService;
    private final OrderMapper orderMapper;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public PaymentService(OrderRepository orderRepository, InventoryService inventoryService,
                          IdempotencyService idempotencyService, OrderMapper orderMapper, Clock clock,
                          PlatformTransactionManager transactionManager) {
        this.orderRepository = orderRepository;
        this.inventoryService = inventoryService;
        this.idempotencyService = idempotencyService;
        this.orderMapper = orderMapper;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public PaymentResultResponse pay(UUID orderId, MockPaymentRequest request, String idempotencyKey) {
        idempotencyService.validateKey(idempotencyKey);
        if (request.getOutcome() == null) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_ERROR, "Request validation failed.");
        }
        String orderIdValue = orderId.toString();
        String requestHash = RequestFingerprint.payment(orderIdValue, request.getOutcome());
        try {
            return transactionTemplate.execute(status -> payInTransaction(orderIdValue, request.getOutcome(),
                    idempotencyKey, requestHash));
        } catch (DataIntegrityViolationException exception) {
            Optional<IdempotencyRecordEntity> winner =
                    idempotencyService.find(IdempotencyService.SCOPE_PAYMENT, idempotencyKey);
            if (winner.isPresent()) {
                return replay(winner.get(), requestHash);
            }
            throw exception;
        }
    }

    private PaymentResultResponse payInTransaction(String orderId, PaymentOutcome requestedOutcome,
                                                   String idempotencyKey, String requestHash) {
        OrderEntity order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.ORDER_NOT_FOUND, "Order was not found."));

        Optional<IdempotencyRecordEntity> existing =
                idempotencyService.find(IdempotencyService.SCOPE_PAYMENT, idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), requestHash);
        }

        PaymentResultResponse result;
        if (order.getStatus() == OrderStatus.PAID) {
            result = new PaymentResultResponse(PaymentResultOutcome.APPROVED,
                    orderMapper.toOrderResponse(order));
        } else if (requestedOutcome == PaymentOutcome.DECLINE) {
            result = new PaymentResultResponse(PaymentResultOutcome.DECLINED,
                    orderMapper.toOrderResponse(order));
        } else {
            inventoryService.decrementAll(quantities(order));
            order.markPaid(Instant.now(clock));
            orderRepository.save(order);
            result = new PaymentResultResponse(PaymentResultOutcome.APPROVED,
                    orderMapper.toOrderResponse(order));
        }

        idempotencyService.save(IdempotencyService.SCOPE_PAYMENT, idempotencyKey, requestHash, 200,
                result, order.getId(), Instant.now(clock));
        return result;
    }

    private Map<String, Integer> quantities(OrderEntity order) {
        Map<String, Integer> quantities = new TreeMap<String, Integer>();
        for (OrderLineEntity line : order.getLines()) {
            Integer previous = quantities.get(line.getItemId());
            quantities.put(line.getItemId(), previous == null
                    ? line.getQuantity()
                    : previous + line.getQuantity());
        }
        return quantities;
    }

    private PaymentResultResponse replay(IdempotencyRecordEntity record, String requestHash) {
        idempotencyService.assertSameRequest(record, requestHash);
        return idempotencyService.readResponse(record, PaymentResultResponse.class);
    }
}
