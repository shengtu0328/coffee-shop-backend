package com.example.coffeeshop.ordering.application;

import com.example.coffeeshop.ordering.api.OrderLineResponse;
import com.example.coffeeshop.ordering.api.OrderResponse;
import com.example.coffeeshop.ordering.api.ReceiptResponse;
import com.example.coffeeshop.ordering.domain.OrderEntity;
import com.example.coffeeshop.ordering.domain.OrderLineEntity;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class OrderMapper {

    public OrderResponse toOrderResponse(OrderEntity order) {
        return new OrderResponse(order.getId(), order.getOrderNumber(), order.getCustomerName(), order.getStatus(),
                order.getCurrency(), toLineResponses(order), order.getSubtotalMinor(), order.getDiscountMinor(),
                order.getTotalMinor(), order.getCreatedAt(), order.getPaidAt());
    }

    public ReceiptResponse toReceiptResponse(OrderEntity order) {
        return new ReceiptResponse(order.getOrderNumber(), order.getCustomerName(), order.getCurrency(),
                order.getSubtotalMinor(), order.getDiscountMinor(), order.getTotalMinor(), order.getPaidAt(),
                toLineResponses(order));
    }

    private List<OrderLineResponse> toLineResponses(OrderEntity order) {
        List<OrderLineResponse> lines = new ArrayList<OrderLineResponse>();
        for (OrderLineEntity line : order.getLines()) {
            lines.add(new OrderLineResponse(line.getItemId(), line.getName(), line.getUnitPriceMinor(),
                    line.getQuantity(), line.getLineTotalMinor()));
        }
        return lines;
    }
}
