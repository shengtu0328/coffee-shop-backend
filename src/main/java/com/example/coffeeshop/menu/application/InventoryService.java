package com.example.coffeeshop.menu.application;

import com.example.coffeeshop.menu.repository.MenuItemRepository;
import com.example.coffeeshop.shared.error.ApiException;
import com.example.coffeeshop.shared.error.ErrorCodes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    private final MenuItemRepository menuItemRepository;

    public InventoryService(MenuItemRepository menuItemRepository) {
        this.menuItemRepository = menuItemRepository;
    }

    /**
     * Deducts all requested quantities inside the caller's transaction. Any failure rolls the
     * whole transaction back, including updates performed for earlier items.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void decrementAll(Map<String, Integer> quantities) {
        List<Map.Entry<String, Integer>> ordered = new ArrayList<Map.Entry<String, Integer>>(quantities.entrySet());
        ordered.sort(Comparator.comparing(Map.Entry::getKey));
        for (Map.Entry<String, Integer> entry : ordered) {
            int updated = menuItemRepository.decrementStock(entry.getKey(), entry.getValue());
            if (updated != 1) {
                throw ApiException.conflict(ErrorCodes.INSUFFICIENT_STOCK,
                        "Requested quantity is not available.", null);
            }
        }
    }
}
