package com.example.coffeeshop.menu.application;

public class MenuItemSnapshot {

    private final String id;
    private final String categoryId;
    private final String name;
    private final long priceMinor;
    private final String currency;
    private final int availableStock;

    public MenuItemSnapshot(String id, String categoryId, String name, long priceMinor,
                            String currency, int availableStock) {
        this.id = id;
        this.categoryId = categoryId;
        this.name = name;
        this.priceMinor = priceMinor;
        this.currency = currency;
        this.availableStock = availableStock;
    }

    public String getId() {
        return id;
    }

    public String getCategoryId() {
        return categoryId;
    }

    public String getName() {
        return name;
    }

    public long getPriceMinor() {
        return priceMinor;
    }

    public String getCurrency() {
        return currency;
    }

    public int getAvailableStock() {
        return availableStock;
    }

    public boolean isAvailable() {
        return availableStock > 0;
    }
}
