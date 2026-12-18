package com.example.coffeeshop.owner;

import com.example.coffeeshop.ordering.api.PaidOrdersResponse;
import com.example.coffeeshop.ordering.application.OrderQueryService;
import com.example.coffeeshop.shared.error.ApiException;
import com.example.coffeeshop.shared.error.ErrorCodes;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/owner")
public class OwnerOrderController {

    private final OrderQueryService orderQueryService;

    public OwnerOrderController(OrderQueryService orderQueryService) {
        this.orderQueryService = orderQueryService;
    }

    @GetMapping("/orders")
    public PaidOrdersResponse getPaidOrders(@RequestParam(name = "status", defaultValue = "PAID") String status) {
        if (!"PAID".equals(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.UNSUPPORTED_ORDER_STATUS,
                    "Only the PAID status is supported.", null);
        }
        return orderQueryService.getPaidOrders();
    }
}
