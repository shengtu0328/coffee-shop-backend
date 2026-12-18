package com.example.coffeeshop.ordering.api;

import javax.validation.constraints.NotNull;

public class MockPaymentRequest {

    @NotNull
    private PaymentOutcome outcome;

    public PaymentOutcome getOutcome() {
        return outcome;
    }

    public void setOutcome(PaymentOutcome outcome) {
        this.outcome = outcome;
    }
}
