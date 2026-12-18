package com.example.coffeeshop.ordering.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.persistence.CascadeType;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.FetchType;
import javax.persistence.Id;
import javax.persistence.OneToMany;
import javax.persistence.OrderBy;
import javax.persistence.Table;

@Entity
@Table(name = "orders")
public class OrderEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "order_number", nullable = false, unique = true, length = 32)
    private String orderNumber;

    @Column(name = "customer_name", nullable = false, length = 80)
    private String customerName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "subtotal_minor", nullable = false)
    private long subtotalMinor;

    @Column(name = "discount_minor", nullable = false)
    private long discountMinor;

    @Column(name = "total_minor", nullable = false)
    private long totalMinor;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("lineIndex ASC")
    private List<OrderLineEntity> lines = new ArrayList<OrderLineEntity>();

    protected OrderEntity() {
    }

    public OrderEntity(String id, String orderNumber, String customerName, OrderStatus status, String currency,
                       long subtotalMinor, long discountMinor, long totalMinor, Instant createdAt) {
        this.id = id;
        this.orderNumber = orderNumber;
        this.customerName = customerName;
        this.status = status;
        this.currency = currency;
        this.subtotalMinor = subtotalMinor;
        this.discountMinor = discountMinor;
        this.totalMinor = totalMinor;
        this.createdAt = createdAt;
    }

    public void addLine(OrderLineEntity line) {
        line.attachTo(this, lines.size());
        lines.add(line);
    }

    public void markPaid(Instant paidAt) {
        this.status = OrderStatus.PAID;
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

    public List<OrderLineEntity> getLines() {
        return Collections.unmodifiableList(lines);
    }
}
