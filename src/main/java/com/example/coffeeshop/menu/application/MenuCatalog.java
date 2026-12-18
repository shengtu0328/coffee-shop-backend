package com.example.coffeeshop.menu.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface MenuCatalog {

    String currency();

    Map<String, MenuItemSnapshot> findItems(Collection<String> itemIds);

    List<ComboOfferSnapshot> activeOffers();
}
