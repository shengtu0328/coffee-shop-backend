package com.example.coffeeshop.ordering.application;

import com.example.coffeeshop.menu.application.ComboOfferSnapshot;
import com.example.coffeeshop.menu.application.MenuItemSnapshot;
import com.example.coffeeshop.ordering.api.OrderItemRequest;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PricingCalculatorTest {

    private final PricingCalculator calculator = new PricingCalculator();

    @Test
    void referenceCartAppliesOneBundle() {
        Map<String, MenuItemSnapshot> items = seededItems();
        List<ComboOfferSnapshot> offers = Collections.singletonList(
                new ComboOfferSnapshot("coffee-pastry", "Coffee and pastry", "cappuccino", "croissant", 700));

        PriceBreakdown result = calculator.calculate(
                Arrays.asList(item("cappuccino", 2), item("croissant", 1)), items, offers);

        assertThat(result.getSubtotalMinor()).isEqualTo(1250);
        assertThat(result.getDiscountMinor()).isEqualTo(100);
        assertThat(result.getTotalMinor()).isEqualTo(1150);
        assertThat(result.getLines()).hasSize(2);
        assertThat(result.getLines().get(0).getLineTotalMinor()).isEqualTo(900);
    }

    @Test
    void multipleBundlesAreDiscounted() {
        Map<String, MenuItemSnapshot> items = seededItems();
        List<ComboOfferSnapshot> offers = Collections.singletonList(
                new ComboOfferSnapshot("coffee-pastry", "Coffee and pastry", "cappuccino", "croissant", 700));

        PriceBreakdown result = calculator.calculate(
                Arrays.asList(item("cappuccino", 3), item("croissant", 2)), items, offers);

        assertThat(result.getSubtotalMinor()).isEqualTo(2050);
        assertThat(result.getDiscountMinor()).isEqualTo(200);
        assertThat(result.getTotalMinor()).isEqualTo(1850);
    }

    @Test
    void buyingOnlyOneSideOfTheOfferHasNoDiscount() {
        Map<String, MenuItemSnapshot> items = seededItems();
        List<ComboOfferSnapshot> offers = Collections.singletonList(
                new ComboOfferSnapshot("coffee-pastry", "Coffee and pastry", "cappuccino", "croissant", 700));

        PriceBreakdown result = calculator.calculate(
                Collections.singletonList(item("cappuccino", 2)), items, offers);

        assertThat(result.getSubtotalMinor()).isEqualTo(900);
        assertThat(result.getDiscountMinor()).isZero();
        assertThat(result.getTotalMinor()).isEqualTo(900);
    }

    @Test
    void anOfferAboveTheRegularPairPriceNeverIncreasesTheOrder() {
        Map<String, MenuItemSnapshot> items = seededItems();
        List<ComboOfferSnapshot> offers = Collections.singletonList(
                new ComboOfferSnapshot("bad-offer", "Not a saving", "cappuccino", "croissant", 900));

        PriceBreakdown result = calculator.calculate(
                Arrays.asList(item("cappuccino", 1), item("croissant", 1)), items, offers);

        assertThat(result.getSubtotalMinor()).isEqualTo(800);
        assertThat(result.getDiscountMinor()).isZero();
        assertThat(result.getTotalMinor()).isEqualTo(800);
    }

    @Test
    void overlappingOffersConsumeEachItemUnitAtMostOnce() {
        Map<String, MenuItemSnapshot> items = new LinkedHashMap<String, MenuItemSnapshot>();
        items.put("a", new MenuItemSnapshot("a", "test", "A", 100, "USD", 10));
        items.put("b", new MenuItemSnapshot("b", "test", "B", 100, "USD", 10));
        items.put("c", new MenuItemSnapshot("c", "test", "C", 100, "USD", 10));
        List<ComboOfferSnapshot> offers = Arrays.asList(
                new ComboOfferSnapshot("ab", "AB", "a", "b", 150),
                new ComboOfferSnapshot("ac", "AC", "a", "c", 160));

        PriceBreakdown result = calculator.calculate(
                Arrays.asList(item("a", 1), item("b", 1), item("c", 1)), items, offers);

        assertThat(result.getSubtotalMinor()).isEqualTo(300);
        assertThat(result.getDiscountMinor()).isEqualTo(50);
        assertThat(result.getTotalMinor()).isEqualTo(250);
    }

    private Map<String, MenuItemSnapshot> seededItems() {
        Map<String, MenuItemSnapshot> items = new LinkedHashMap<String, MenuItemSnapshot>();
        items.put("cappuccino", new MenuItemSnapshot("cappuccino", "beverages", "Cappuccino", 450, "USD", 10));
        items.put("croissant", new MenuItemSnapshot("croissant", "bakery", "Croissant", 350, "USD", 8));
        items.put("cookie", new MenuItemSnapshot("cookie", "bakery", "Cookie", 250, "USD", 12));
        return items;
    }

    private OrderItemRequest item(String itemId, int quantity) {
        OrderItemRequest request = new OrderItemRequest();
        request.setItemId(itemId);
        request.setQuantity(quantity);
        return request;
    }
}
