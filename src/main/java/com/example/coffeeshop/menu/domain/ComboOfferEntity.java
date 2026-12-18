package com.example.coffeeshop.menu.domain;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

@Entity
@Table(name = "combo_offers")
public class ComboOfferEntity {

    @Id
    @Column(length = 64)
    private String id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "first_item_id", nullable = false, length = 64)
    private String firstItemId;

    @Column(name = "second_item_id", nullable = false, length = 64)
    private String secondItemId;

    @Column(name = "bundle_price_minor", nullable = false)
    private long bundlePriceMinor;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected ComboOfferEntity() {
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getFirstItemId() {
        return firstItemId;
    }

    public String getSecondItemId() {
        return secondItemId;
    }

    public long getBundlePriceMinor() {
        return bundlePriceMinor;
    }

    public boolean isActive() {
        return active;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
