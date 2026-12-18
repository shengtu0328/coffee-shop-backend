package com.example.coffeeshop.menu.api;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

@JsonPropertyOrder({"id", "name", "firstItemId", "secondItemId", "bundlePriceMinor", "active"})
public class ComboOfferResponse {

    private final String id;
    private final String name;
    private final String firstItemId;
    private final String secondItemId;
    private final long bundlePriceMinor;
    private final boolean active;

    public ComboOfferResponse(String id, String name, String firstItemId, String secondItemId,
                              long bundlePriceMinor, boolean active) {
        this.id = id;
        this.name = name;
        this.firstItemId = firstItemId;
        this.secondItemId = secondItemId;
        this.bundlePriceMinor = bundlePriceMinor;
        this.active = active;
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
}
