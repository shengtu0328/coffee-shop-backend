package com.example.coffeeshop.ordering.api;

import com.example.coffeeshop.ordering.domain.OrderStatus;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.Instant;
import java.util.List;

@JsonPropertyOrder({"id", "orderNumber", "customerName", "status", "currency", "lines",
        "subtotalMinor", "discountMinor", "totalMinor", "createdAt", "paidAt"})
public class OrderResponse {

    private final String id;
    private final String orderNumber;
    private final String customerName;
    private final OrderStatus status;
    private final String currency;
    private final List<OrderLineResponse> lines;
    private final long subtotalMinor;
    private final long discountMinor;
    private final long totalMinor;
    private final Instant createdAt;
    private final Instant paidAt;

    public OrderResponse(String id, String orderNumber, String customerName, OrderStatus status, String currency,
                         List<OrderLineResponse> lines, long subtotalMinor, long discountMinor, long totalMinor,
                         Instant createdAt, Instant paidAt) {
        this.id = id;
        this.orderNumber = orderNumber;
        this.customerName = customerName;
        this.status = status;
        this.currency = currency;
        this.lines = lines;
        this.subtotalMinor = subtotalMinor;
        this.discountMinor = discountMinor;
        this.totalMinor = totalMinor;
        this.createdAt = createdAt;
        this.paidAt = paidAt;
    }

    public String getId() {
        return id;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public String getCustomerName() {
        return customerName;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public List<OrderLineResponse> getLines() {
        return lines;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPaidAt() {
        return paidAt;
    }
}
