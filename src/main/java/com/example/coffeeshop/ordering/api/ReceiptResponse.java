package com.example.coffeeshop.ordering.api;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.Instant;
import java.util.List;

@JsonPropertyOrder({"orderNumber", "customerName", "currency", "subtotalMinor", "discountMinor",
        "totalMinor", "paidAt", "lines"})
public class ReceiptResponse {

    private final String orderNumber;
    private final String customerName;
    private final String currency;
    private final long subtotalMinor;
    private final long discountMinor;
    private final long totalMinor;
    private final Instant paidAt;
    private final List<OrderLineResponse> lines;

    public ReceiptResponse(String orderNumber, String customerName, String currency, long subtotalMinor,
                           long discountMinor, long totalMinor, Instant paidAt, List<OrderLineResponse> lines) {
        this.orderNumber = orderNumber;
        this.customerName = customerName;
        this.currency = currency;
        this.subtotalMinor = subtotalMinor;
        this.discountMinor = discountMinor;
        this.totalMinor = totalMinor;
        this.paidAt = paidAt;
        this.lines = lines;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCurrency() {
        return currency;
    }

    public long getSubtotalMinor() {
        return subtotalMinor;
    }

    public long getDiscountMinor() {
        return discountMinor;
    }

    public long getTotalMinor() {
        return totalMinor;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public List<OrderLineResponse> getLines() {
        return lines;
    }
}
