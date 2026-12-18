package com.example.coffeeshop.menu.api;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;

@JsonPropertyOrder({"currency", "categories", "items", "comboOffers"})
public class MenuResponse {

    private final String currency;
    private final List<CategoryResponse> categories;
    private final List<MenuItemResponse> items;
    private final List<ComboOfferResponse> comboOffers;

    public MenuResponse(String currency, List<CategoryResponse> categories,
                        List<MenuItemResponse> items, List<ComboOfferResponse> comboOffers) {
        this.currency = currency;
        this.categories = categories;
        this.items = items;
        this.comboOffers = comboOffers;
    }

    public String getCurrency() {
        return currency;
    }

    public List<CategoryResponse> getCategories() {
        return categories;
    }

    public List<MenuItemResponse> getItems() {
        return items;
    }

    public List<ComboOfferResponse> getComboOffers() {
        return comboOffers;
    }
}
