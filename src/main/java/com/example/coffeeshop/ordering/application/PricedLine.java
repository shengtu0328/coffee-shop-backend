package com.example.coffeeshop.ordering.application;

public class PricedLine {

    private final String itemId;
    private final String name;
    private final long unitPriceMinor;
    private final int quantity;
    private final long lineTotalMinor;

    public PricedLine(String itemId, String name, long unitPriceMinor, int quantity, long lineTotalMinor) {
        this.itemId = itemId;
        this.name = name;
        this.unitPriceMinor = unitPriceMinor;
        this.quantity = quantity;
        this.lineTotalMinor = lineTotalMinor;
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
