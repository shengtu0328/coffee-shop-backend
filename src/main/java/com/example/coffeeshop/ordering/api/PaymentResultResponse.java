package com.example.coffeeshop.ordering.api;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

@JsonPropertyOrder({"outcome", "order"})
public class PaymentResultResponse {

    private final PaymentResultOutcome outcome;
    private final OrderResponse order;

    public PaymentResultResponse(PaymentResultOutcome outcome, OrderResponse order) {
        this.outcome = outcome;
        this.order = order;
    }

    public PaymentResultOutcome getOutcome() {
        return outcome;
    }

    public OrderResponse getOrder() {
        return order;
    }
}
