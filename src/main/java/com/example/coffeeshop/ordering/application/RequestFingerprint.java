package com.example.coffeeshop.ordering.application;

import com.example.coffeeshop.ordering.api.OrderItemRequest;
import com.example.coffeeshop.ordering.api.PaymentOutcome;
import com.example.coffeeshop.shared.Hashing;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class RequestFingerprint {

    private RequestFingerprint() {
    }

    public static String createOrder(String customerName, List<OrderItemRequest> items) {
        List<OrderItemRequest> sorted = new ArrayList<OrderItemRequest>(items);
        Collections.sort(sorted, new Comparator<OrderItemRequest>() {
            @Override
            public int compare(OrderItemRequest left, OrderItemRequest right) {
                int byId = left.getItemId().compareTo(right.getItemId());
                if (byId != 0) {
                    return byId;
                }
                return Integer.compare(left.getQuantity(), right.getQuantity());
            }
        });

        StringBuilder canonical = new StringBuilder("create-order\n");
        canonical.append("customer=").append(customerName.length()).append(':').append(customerName).append('\n');
        for (OrderItemRequest item : sorted) {
            canonical.append("item=").append(item.getItemId().length()).append(':')
                    .append(item.getItemId()).append('=').append(item.getQuantity()).append('\n');
        }
        return Hashing.sha256(canonical.toString());
    }

    public static String payment(String orderId, PaymentOutcome outcome) {
        return Hashing.sha256("payment\norder=" + orderId.length() + ":" + orderId
                + "\noutcome=" + outcome.name() + "\n");
    }
}
