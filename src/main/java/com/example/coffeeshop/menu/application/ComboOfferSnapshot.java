package com.example.coffeeshop.menu.application;

public class ComboOfferSnapshot {

    private final String id;
    private final String name;
    private final String firstItemId;
    private final String secondItemId;
    private final long bundlePriceMinor;

    public ComboOfferSnapshot(String id, String name, String firstItemId, String secondItemId,
                              long bundlePriceMinor) {
        this.id = id;
        this.name = name;
        this.firstItemId = firstItemId;
        this.secondItemId = secondItemId;
        this.bundlePriceMinor = bundlePriceMinor;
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
}
