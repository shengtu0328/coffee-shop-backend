package com.example.coffeeshop.ordering.api;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;

@JsonPropertyOrder({"orders"})
public class PaidOrdersResponse {

    private final List<OrderResponse> orders;

    public PaidOrdersResponse(List<OrderResponse> orders) {
        this.orders = orders;
    }

    public List<OrderResponse> getOrders() {
        return orders;
    }
}
