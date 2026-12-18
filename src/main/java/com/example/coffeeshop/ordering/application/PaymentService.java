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

    /**
     * 处理模拟付款，并在此入口完成幂等键校验和事务编排。
     *
     * <p>幂等实现：</p>
     * <ul>
     *     <li>先校验幂等键和付款结果，再用订单 ID 与 outcome 生成规范化请求指纹；订单 ID 参与指纹，
     *         防止同一个 key 被复用到另一个订单。</li>
     *     <li>真正的幂等判断在 {@link #payInTransaction} 中、取得订单行锁之后进行。同一 key 且指纹
     *         相同时，直接重放已保存的付款结果；同一 key 但指纹不同则由 {@link #replay} 返回
     *         409 IDEMPOTENCY_KEY_REUSED，不会再次扣库存。</li>
     *     <li>如果并发请求同时使用同一个 key，数据库对 (scope, idempotency_key) 的唯一约束只允许
     *         一个事务提交；失败事务回滚后，通过 catch 分支读取胜出事务的记录并重放。</li>
     * </ul>
     *
     * <p>原子性实现：</p>
     * <p>{@link TransactionTemplate} 将付款处理包裹在一个数据库事务中。批准时，
     * {@code InventoryService.decrementAll} 在同一事务中执行带条件的库存 UPDATE，
     * 随后同一事务调用 {@code markPaid}、保存订单并写入幂等记录。任一商品库存不足都会抛出异常，
     * 事务整体回滚；因此库存扣减和 PENDING_PAYMENT -> PAID 的状态转换要么同时生效，要么都不生效。</p>
     *
     * @param orderId        订单 ID
     * @param request        模拟付款请求，包含 APPROVE 或 DECLINE
     * @param idempotencyKey 客户端生成的幂等键
     * @return 付款结果；重复请求返回之前保存的付款结果
     */
    public PaymentResultResponse pay(UUID orderId, MockPaymentRequest request, String idempotencyKey) {
        // 幂等键格式和请求基本结构不合法时直接返回 400，不进入事务。
        idempotencyService.validateKey(idempotencyKey);
        if (request.getOutcome() == null) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_ERROR, "Request validation failed.");
        }
        String orderIdValue = orderId.toString();
        String requestHash = RequestFingerprint.payment(orderIdValue, request.getOutcome());
        try {
            // 库存、订单状态和幂等结果必须在同一个事务中提交或回滚。
            return transactionTemplate.execute(status -> payInTransaction(orderIdValue, request.getOutcome(),
                    idempotencyKey, requestHash));
        } catch (DataIntegrityViolationException exception) {
            // 并发同 key 的创建/付款由唯一约束决胜；如果胜出记录已经存在，则按幂等规则重放。
            Optional<IdempotencyRecordEntity> winner =
                    idempotencyService.find(IdempotencyService.SCOPE_PAYMENT, idempotencyKey);
            if (winner.isPresent()) {
                return replay(winner.get(), requestHash);
            }
            throw exception;
        }
    }

    /**
     * 在单个事务中执行付款状态转换、库存扣减和幂等结果保存。
     *
     * <p>该方法先锁定订单行，再检查该 key 是否已经处理过。这样同一订单的并发付款会串行化：
     * 同一 key 的重复请求只能重放，不能再次扣库存；不同 key 的请求则按订单当前状态处理。
     * 批准路径中的库存扣减和 PAID 状态转换共用同一事务，任何库存不足都会让整笔事务回滚。</p>
     *
     * @param orderId          订单 ID
     * @param requestedOutcome 客户端请求的模拟结果
     * @param idempotencyKey   幂等键
     * @param requestHash      订单 ID 与 outcome 的规范化请求指纹
     * @return 本次事务处理得到或重放的付款结果
     */
    private PaymentResultResponse payInTransaction(String orderId, PaymentOutcome requestedOutcome,
                                                   String idempotencyKey, String requestHash) {
        // 悲观写锁：同一订单的并发付款在此串行执行，避免重复状态转换和重复扣库存。
        OrderEntity order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.ORDER_NOT_FOUND, "Order was not found."));

        // 幂等记录在取得订单锁后检查，因此同一订单同一 key 的并发请求不会同时通过检查。
        Optional<IdempotencyRecordEntity> existing =
                idempotencyService.find(IdempotencyService.SCOPE_PAYMENT, idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), requestHash);
        }

        PaymentResultResponse result;
        if (order.getStatus() == OrderStatus.PAID) {
            // PAID 是终态：使用新 key 的请求只返回当前已批准状态，绝不再扣减库存。
            result = new PaymentResultResponse(PaymentResultOutcome.APPROVED,
                    orderMapper.toOrderResponse(order));
        } else if (requestedOutcome == PaymentOutcome.DECLINE) {
            // 拒付是非破坏性的：不扣库存、不改变订单状态，只保存一条可重放的拒付结果。
            result = new PaymentResultResponse(PaymentResultOutcome.DECLINED,
                    orderMapper.toOrderResponse(order));
        } else {
            // 批准路径：当前事务内完成库存校验/扣减、PAID 转换和订单保存。
            // InventoryService 使用 UPDATE ... WHERE available_stock >= quantity 的条件更新；
            // 任一商品不满足条件时抛出 INSUFFICIENT_STOCK，整笔事务回滚。
            inventoryService.decrementAll(quantities(order));
            order.markPaid(Instant.now(clock));
            orderRepository.save(order);
            result = new PaymentResultResponse(PaymentResultOutcome.APPROVED,
                    orderMapper.toOrderResponse(order));
        }

        // 成功结果与业务状态在同一事务中提交；库存不足等 4xx 失败不会走到这里，因此不会缓存失败结果。
        idempotencyService.save(IdempotencyService.SCOPE_PAYMENT, idempotencyKey, requestHash, 200,
                result, order.getId(), Instant.now(clock));
        return result;
    }

    /**
     * 汇总订单中每个商品需要扣减的总数量。
     *
     * <p>使用 TreeMap 以商品 ID 升序排列。{@code InventoryService.decrementAll} 会按这个顺序
     * 执行库存更新，让涉及多个商品的付款交易以相同顺序加锁，降低并发事务互相死锁的概率。</p>
     *
     * @param order 待付款订单
     * @return 商品 ID 到扣减数量的有序映射
     */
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

    /**
     * 重放同一幂等键对应的付款结果。
     *
     * <p>先比较请求指纹：同一 key 被不同订单或不同 outcome 复用时抛出
     * {@code 409 IDEMPOTENCY_KEY_REUSED}；指纹相同则反序列化之前保存的结果，避免重复扣库存。</p>
     *
     * @param record      之前的幂等记录
     * @param requestHash 本次请求指纹
     * @return 之前保存的付款结果
     */
    private PaymentResultResponse replay(IdempotencyRecordEntity record, String requestHash) {
        idempotencyService.assertSameRequest(record, requestHash);
        return idempotencyService.readResponse(record, PaymentResultResponse.class);
    }
}
