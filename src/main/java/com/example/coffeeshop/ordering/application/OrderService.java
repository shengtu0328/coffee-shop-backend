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

    /**
     * 创建订单，并负责处理创建接口的幂等语义。
     *
     * <p>处理顺序：</p>
     * <ol>
     *     <li>校验幂等键、客户名和明细的基本结构；</li>
     *     <li>生成规范化请求指纹。若该 key 已存在，则校验指纹并重放之前保存的响应；</li>
     *     <li>在单个事务中校验商品和库存、计算价格快照、生成订单号、保存订单和幂等记录；</li>
     *     <li>若并发请求同时使用同一 key，由数据库唯一约束决定胜出者；失败方回滚后读取并重放胜出方的响应。</li>
     * </ol>
     *
     * @param request        客户端下单请求
     * @param idempotencyKey 客户端生成的幂等键
     * @return 新建订单响应，或同一幂等键对应的已保存响应
     */
    public OrderResponse createOrder(CreateOrderRequest request, String idempotencyKey) {
        // 先校验幂等键格式，确保后续查询和唯一约束使用合法的 key。
        idempotencyService.validateKey(idempotencyKey);
        String customerName = request.getCustomerName() == null ? "" : request.getCustomerName().trim();
        if (customerName.isEmpty() || request.getItems() == null || request.getItems().isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_ERROR, "Request validation failed.");
        }

        // 规范化请求指纹用于区分"同一个 key + 同一个请求"和"同一个 key + 不同请求"。
        String requestHash = RequestFingerprint.createOrder(customerName, request.getItems());
        Optional<IdempotencyRecordEntity> existing =
                idempotencyService.find(IdempotencyService.SCOPE_CREATE_ORDER, idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), requestHash);
        }

        try {
            // 订单、订单明细和幂等记录必须在同一个事务中提交或回滚。
            return transactionTemplate.execute(status -> createInTransaction(request, customerName,
                    idempotencyKey, requestHash));
        } catch (DataIntegrityViolationException exception) {
            // 并发情况下唯一约束可能让当前事务失败；如果已有胜出请求，则按幂等规则重放其结果。
            Optional<IdempotencyRecordEntity> winner =
                    idempotencyService.find(IdempotencyService.SCOPE_CREATE_ORDER, idempotencyKey);
            if (winner.isPresent()) {
                return replay(winner.get(), requestHash);
            }
            throw exception;
        }
    }

    /**
     * 在调用方已开启的事务中完成订单创建。
     *
     * <p>该方法只校验当前库存，不预占库存；真正扣减库存发生在付款事务中。随后使用服务端当前价格和
     * 有效组合优惠计算价格快照，分配订单号并保存订单及明细。最后把本次成功响应写入幂等记录。
     * 任何校验失败或持久化异常都会使整个事务回滚，不会留下半个订单或孤立的幂等记录。</p>
     *
     * @param request        已通过入口基本校验的下单请求
     * @param customerName   去除首尾空白后的客户名
     * @param idempotencyKey 幂等键
     * @param requestHash    规范化后的请求指纹
     * @return 新建订单的响应
     */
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

    /**
     * 重放同一幂等键对应的成功响应。
     *
     * <p>先比较本次请求指纹与记录中的指纹：如果同一个 key 被用于不同请求，则抛出
     * {@code 409 IDEMPOTENCY_KEY_REUSED}；否则反序列化并返回之前保存的订单响应，避免重复创建订单。</p>
     *
     * @param record      已存在的幂等记录
     * @param requestHash 本次请求的规范化指纹
     * @return 之前保存的订单响应
     */
    private OrderResponse replay(IdempotencyRecordEntity record, String requestHash) {
        idempotencyService.assertSameRequest(record, requestHash);
        return idempotencyService.readResponse(record, OrderResponse.class);
    }
}
