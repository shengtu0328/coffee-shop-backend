package com.example.coffeeshop.ordering.domain;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;

@Entity
@Table(name = "order_lines")
public class OrderLineEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private OrderEntity order;

    @Column(name = "line_index", nullable = false)
    private int lineIndex;

    @Column(name = "item_id", nullable = false, length = 64)
    private String itemId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "unit_price_minor", nullable = false)
    private long unitPriceMinor;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "line_total_minor", nullable = false)
    private long lineTotalMinor;

    protected OrderLineEntity() {
    }

    public OrderLineEntity(String itemId, String name, long unitPriceMinor, int quantity, long lineTotalMinor) {
        this.itemId = itemId;
        this.name = name;
        this.unitPriceMinor = unitPriceMinor;
        this.quantity = quantity;
        this.lineTotalMinor = lineTotalMinor;
    }

    void attachTo(OrderEntity order, int index) {
        this.order = order;
        this.lineIndex = index;
    }

    public String getItemId() {
        return itemId;
    }

    public String getName() {
        return name;
    }

    public long getUnitPriceMinor() {
        return unitPriceMinor;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getLineTotalMinor() {
        return lineTotalMinor;
    }
}
