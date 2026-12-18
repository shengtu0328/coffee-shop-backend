package com.example.coffeeshop.ordering.application;

import java.util.List;

public class PriceBreakdown {

    private final List<PricedLine> lines;
    private final long subtotalMinor;
    private final long discountMinor;
    private final long totalMinor;

    public PriceBreakdown(List<PricedLine> lines, long subtotalMinor, long discountMinor, long totalMinor) {
        this.lines = lines;
        this.subtotalMinor = subtotalMinor;
        this.discountMinor = discountMinor;
        this.totalMinor = totalMinor;
    }

    public List<PricedLine> getLines() {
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
}
