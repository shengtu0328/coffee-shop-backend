package com.example.coffeeshop.menu.application;

import com.example.coffeeshop.menu.api.ComboOfferResponse;
import com.example.coffeeshop.menu.api.MenuItemResponse;
import com.example.coffeeshop.menu.api.MenuResponse;
import com.example.coffeeshop.menu.domain.ComboOfferEntity;
import com.example.coffeeshop.menu.domain.MenuItemEntity;
import com.example.coffeeshop.menu.repository.CategoryRepository;
import com.example.coffeeshop.menu.repository.ComboOfferRepository;
import com.example.coffeeshop.menu.repository.MenuItemRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MenuService implements MenuCatalog {

    private final CategoryRepository categoryRepository;
    private final MenuItemRepository menuItemRepository;
    private final ComboOfferRepository comboOfferRepository;
    private final String currency;

    public MenuService(CategoryRepository categoryRepository,
                       MenuItemRepository menuItemRepository,
                       ComboOfferRepository comboOfferRepository,
                       @Value("${coffeeshop.currency}") String currency) {
        this.categoryRepository = categoryRepository;
        this.menuItemRepository = menuItemRepository;
        this.comboOfferRepository = comboOfferRepository;
        this.currency = currency;
    }

    @Transactional(readOnly = true)
    public MenuResponse getMenu() {
        List<com.example.coffeeshop.menu.api.CategoryResponse> categories = new ArrayList<com.example.coffeeshop.menu.api.CategoryResponse>();
        categoryRepository.findAllByOrderBySortOrderAscIdAsc().forEach(category ->
                categories.add(new com.example.coffeeshop.menu.api.CategoryResponse(category.getId(), category.getName())));

        List<MenuItemResponse> items = new ArrayList<MenuItemResponse>();
        menuItemRepository.findAllByOrderBySortOrderAscIdAsc().forEach(item ->
                items.add(toMenuItemResponse(item)));

        List<ComboOfferResponse> offers = new ArrayList<ComboOfferResponse>();
        comboOfferRepository.findByActiveTrueOrderBySortOrderAscIdAsc().forEach(offer ->
                offers.add(new ComboOfferResponse(offer.getId(), offer.getName(), offer.getFirstItemId(),
                        offer.getSecondItemId(), offer.getBundlePriceMinor(), offer.isActive())));

        return new MenuResponse(currency, categories, items, offers);
    }

    @Override
    @Transactional(readOnly = true)
    public String currency() {
        return currency;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, MenuItemSnapshot> findItems(Collection<String> itemIds) {
        List<MenuItemEntity> found = menuItemRepository.findAllById(itemIds);
        Map<String, MenuItemSnapshot> result = new LinkedHashMap<String, MenuItemSnapshot>();
        for (MenuItemEntity item : found) {
            result.put(item.getId(), toSnapshot(item));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ComboOfferSnapshot> activeOffers() {
        List<ComboOfferSnapshot> offers = new ArrayList<ComboOfferSnapshot>();
        for (ComboOfferEntity offer : comboOfferRepository.findByActiveTrueOrderBySortOrderAscIdAsc()) {
            offers.add(new ComboOfferSnapshot(offer.getId(), offer.getName(), offer.getFirstItemId(),
                    offer.getSecondItemId(), offer.getBundlePriceMinor()));
        }
        return offers;
    }

    private MenuItemResponse toMenuItemResponse(MenuItemEntity item) {
        return new MenuItemResponse(item.getId(), item.getCategoryId(), item.getName(), item.getPriceMinor(),
                item.getCurrency(), item.getAvailableStock(), item.getAvailableStock() > 0);
    }

    private MenuItemSnapshot toSnapshot(MenuItemEntity item) {
        return new MenuItemSnapshot(item.getId(), item.getCategoryId(), item.getName(), item.getPriceMinor(),
                item.getCurrency(), item.getAvailableStock());
    }
}
