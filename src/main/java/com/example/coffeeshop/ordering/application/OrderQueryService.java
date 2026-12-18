package com.example.coffeeshop.ordering.application;

import com.example.coffeeshop.ordering.api.OrderResponse;
import com.example.coffeeshop.ordering.api.PaidOrdersResponse;
import com.example.coffeeshop.ordering.api.ReceiptResponse;
import com.example.coffeeshop.ordering.domain.OrderEntity;
import com.example.coffeeshop.ordering.domain.OrderStatus;
import com.example.coffeeshop.ordering.repository.OrderRepository;
import com.example.coffeeshop.shared.error.ApiException;
import com.example.coffeeshop.shared.error.ErrorCodes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderQueryService {

    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;

    public OrderQueryService(OrderRepository orderRepository, OrderMapper orderMapper) {
        this.orderRepository = orderRepository;
        this.orderMapper = orderMapper;
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(UUID orderId) {
        return orderMapper.toOrderResponse(loadOrder(orderId));
    }

    @Transactional(readOnly = true)
    public ReceiptResponse getReceipt(UUID orderId) {
        OrderEntity order = loadOrder(orderId);
        if (order.getStatus() != OrderStatus.PAID) {
            throw ApiException.conflict(ErrorCodes.ORDER_NOT_PAID,
                    "Receipt is available only after confirmed payment.", null);
        }
        return orderMapper.toReceiptResponse(order);
    }

    @Transactional(readOnly = true)
    public PaidOrdersResponse getPaidOrders() {
        List<OrderResponse> orders = new ArrayList<OrderResponse>();
        for (OrderEntity order : orderRepository.findByStatusOrderByPaidAtAscOrderNumberAsc(OrderStatus.PAID)) {
            orders.add(orderMapper.toOrderResponse(order));
        }
        return new PaidOrdersResponse(orders);
    }

    private OrderEntity loadOrder(UUID orderId) {
        return orderRepository.findDetailedById(orderId.toString())
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.ORDER_NOT_FOUND, "Order was not found."));
    }
}
