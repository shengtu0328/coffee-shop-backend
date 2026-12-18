package com.example.coffeeshop.ordering.api;

import java.util.ArrayList;
import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.Size;

public class CreateOrderRequest {

    @NotBlank
    @Size(max = 80)
    private String customerName;

    @NotEmpty
    @Valid
    private List<OrderItemRequest> items = new ArrayList<OrderItemRequest>();

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public List<OrderItemRequest> getItems() {
        return items;
    }

    public void setItems(List<OrderItemRequest> items) {
        this.items = items;
    }
}
