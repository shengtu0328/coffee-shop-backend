package com.example.coffeeshop.ordering.application;

import com.example.coffeeshop.menu.application.ComboOfferSnapshot;
import com.example.coffeeshop.menu.application.MenuItemSnapshot;
import com.example.coffeeshop.ordering.api.OrderItemRequest;
import com.example.coffeeshop.shared.error.ApiException;
import com.example.coffeeshop.shared.error.ErrorCodes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class PricingCalculator {

    public PriceBreakdown calculate(List<OrderItemRequest> requestedItems,
                                    Map<String, MenuItemSnapshot> items,
                                    List<ComboOfferSnapshot> activeOffers) {
        try {
            List<PricedLine> lines = new ArrayList<PricedLine>();
            Map<String, Integer> remaining = new LinkedHashMap<String, Integer>();
            long subtotal = 0L;

            for (OrderItemRequest requested : requestedItems) {
                MenuItemSnapshot item = items.get(requested.getItemId());
                if (item == null) {
                    throw itemNotFound(requested.getItemId());
                }
                long lineTotal = Math.multiplyExact(item.getPriceMinor(), requested.getQuantity().longValue());
                subtotal = Math.addExact(subtotal, lineTotal);
                lines.add(new PricedLine(item.getId(), item.getName(), item.getPriceMinor(),
                        requested.getQuantity(), lineTotal));
                Integer previous = remaining.get(item.getId());
                remaining.put(item.getId(), previous == null
                        ? requested.getQuantity()
                        : Math.addExact(previous, requested.getQuantity()));
            }

            long discount = 0L;
            for (ComboOfferSnapshot offer : activeOffers) {
                Integer firstAvailable = remaining.get(offer.getFirstItemId());
                Integer secondAvailable = remaining.get(offer.getSecondItemId());
                if (firstAvailable == null || secondAvailable == null) {
                    continue;
                }
                int bundles = Math.min(firstAvailable, secondAvailable);
                if (bundles <= 0) {
                    continue;
                }
                MenuItemSnapshot first = items.get(offer.getFirstItemId());
                MenuItemSnapshot second = items.get(offer.getSecondItemId());
                if (first == null || second == null) {
                    continue;
                }
                long regularPairPrice = Math.addExact(first.getPriceMinor(), second.getPriceMinor());
                long savingPerBundle = regularPairPrice - offer.getBundlePriceMinor();
                if (savingPerBundle <= 0) {
                    continue;
                }
                discount = Math.addExact(discount, Math.multiplyExact(savingPerBundle, (long) bundles));
                remaining.put(offer.getFirstItemId(), firstAvailable - bundles);
                remaining.put(offer.getSecondItemId(), secondAvailable - bundles);
            }

            discount = Math.min(discount, subtotal);
            long total = Math.subtractExact(subtotal, discount);
            return new PriceBreakdown(lines, subtotal, discount, total);
        } catch (ArithmeticException exception) {
            throw ApiException.unprocessable(ErrorCodes.PRICE_OVERFLOW,
                    "Order pricing exceeds the supported range.");
        }
    }

    private ApiException itemNotFound(String itemId) {
        Map<String, Object> details = new LinkedHashMap<String, Object>();
        details.put("itemId", itemId);
        return new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                ErrorCodes.ITEM_NOT_FOUND, "One or more requested items are not available.", details);
    }
}
