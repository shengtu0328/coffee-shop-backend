package com.example.coffeeshop;

import com.example.coffeeshop.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/reset-db.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrderApiIntegrationTest extends ApiTestSupport {

    private static final String OWNER_USERNAME = "owner";
    private static final String OWNER_PASSWORD = "coffee-demo-2026";

    @Test
    void menuMatchesReferenceFixture() throws Exception {
        mockMvc.perform(get("/api/v1/menu"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(fixtures.get("menu").toString(), true));
    }

    @Test
    void createsPendingOrderWithReferencePricingAndDoesNotDeductStock() throws Exception {
        JsonNode request = fixtures.get("createOrderRequest");
        MvcResult result = postOrder("create-order-0001", request);
        assertThat(result.getResponse().getStatus())
                .as(result.getResponse().getContentAsString())
                .isEqualTo(201);
        JsonNode order = json(result);

        UUID.fromString(order.get("id").asText());
        assertThat(order.get("orderNumber").asText()).isEqualTo("C-1001");
        assertThat(order.get("customerName").asText()).isEqualTo("Alex");
        assertThat(order.get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(order.get("currency").asText()).isEqualTo("USD");
        assertThat(order.get("lines")).isEqualTo(fixtures.get("orderPending").get("lines"));
        assertThat(order.get("subtotalMinor").asLong()).isEqualTo(1250);
        assertThat(order.get("discountMinor").asLong()).isEqualTo(100);
        assertThat(order.get("totalMinor").asLong()).isEqualTo(1150);
        assertThat(order.get("createdAt").asText()).isNotBlank();
        assertThat(order.get("paidAt").isNull()).isTrue();
        assertThat(stock("cappuccino")).isEqualTo(10);
        assertThat(stock("croissant")).isEqualTo(8);
        assertThat(orderCount()).isEqualTo(1);
    }

    @Test
    void readsCurrentOrderAndRejectsUnknownOrMalformedIds() throws Exception {
        JsonNode order = createOrder("create-order-0002", fixtures.get("createOrderRequest"));

        mockMvc.perform(get("/api/v1/orders/{id}", order.get("id").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.totalMinor").value(1150));

        mockMvc.perform(get("/api/v1/orders/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(content().json("{\"code\":\"ORDER_NOT_FOUND\"}", false));

        mockMvc.perform(get("/api/v1/orders/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"code\":\"INVALID_ORDER_ID\"}", false));
    }

    @Test
    void requiresAValidIdempotencyKeyAndCreatesNothingWhenMissingOrTooShort() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fixtures.get("createOrderRequest").toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));

        mockMvc.perform(post("/api/v1/orders")
                        .header("Idempotency-Key", "short")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fixtures.get("createOrderRequest").toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IDEMPOTENCY_KEY"));

        assertThat(orderCount()).isZero();
    }

    @Test
    void rejectsInvalidQuantitiesUnknownItemsAndDuplicateLinesWithoutPersisting() throws Exception {
        MvcResult invalidQuantity = postOrder("create-order-0003",
                orderRequest("Alex", "cappuccino", 0));
        assertThat(invalidQuantity.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(invalidQuantity).get("code").asText()).isEqualTo("VALIDATION_ERROR");

        MvcResult unknownItem = postOrder("create-order-0004",
                orderRequest("Alex", "espresso", 1));
        assertThat(unknownItem.getResponse().getStatus()).isEqualTo(422);
        assertThat(json(unknownItem).get("code").asText()).isEqualTo("ITEM_NOT_FOUND");

        MvcResult duplicateLine = postOrder("create-order-0005",
                orderRequest("Alex", "cappuccino", 1, "cappuccino", 1));
        assertThat(duplicateLine.getResponse().getStatus()).isEqualTo(422);
        assertThat(json(duplicateLine).get("code").asText()).isEqualTo("DUPLICATE_ITEM");

        assertThat(orderCount()).isZero();
    }

    @Test
    void rejectsOrderCreationAboveCurrentStock() throws Exception {
        MvcResult result = postOrder("create-order-0006",
                orderRequest("Alex", "cappuccino", 11));

        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(result)).isEqualTo(fixtures.get("errors").get("insufficientStock"));
        assertThat(orderCount()).isZero();
    }

    @Test
    void duplicateCreateKeyReplaysSavedResponseAndOnlyOneOrderExists() throws Exception {
        JsonNode first = createOrder("create-order-0007", fixtures.get("createOrderRequest"));
        JsonNode second = createOrder("create-order-0007",
                orderRequest("Alex", "croissant", 1, "cappuccino", 2));

        assertThat(second).isEqualTo(first);
        assertThat(second.get("id").asText()).isEqualTo(first.get("id").asText());
        assertThat(orderCount()).isEqualTo(1);
    }

    @Test
    void reusingCreateKeyForDifferentPayloadReturnsConflictAndLeavesOriginalUnchanged() throws Exception {
        JsonNode original = createOrder("create-order-0008", fixtures.get("createOrderRequest"));

        MvcResult conflict = postOrder("create-order-0008",
                orderRequest("Alex", "cappuccino", 3, "croissant", 1));

        assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(conflict)).isEqualTo(fixtures.get("errors").get("idempotencyConflict"));
        assertThat(orderCount()).isEqualTo(1);

        mockMvc.perform(get("/api/v1/orders/{id}", original.get("id").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(original.get("id").asText()))
                .andExpect(jsonPath("$.totalMinor").value(1150));
    }

    @Test
    void declinedPaymentIsNonDestructiveAndAllowsLaterApproval() throws Exception {
        JsonNode created = createOrder("create-order-0009", fixtures.get("createOrderRequest"));
        String orderId = created.get("id").asText();

        MvcResult declined = pay(orderId, "payment-decline-0001", "DECLINE");
        assertThat(declined.getResponse().getStatus()).isEqualTo(200);
        JsonNode declinedBody = json(declined);
        assertThat(declinedBody.get("outcome").asText()).isEqualTo("DECLINED");
        assertThat(declinedBody.get("order").get("status").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(declinedBody.get("order").get("paidAt").isNull()).isTrue();
        assertThat(stock("cappuccino")).isEqualTo(10);
        assertThat(stock("croissant")).isEqualTo(8);

        mockMvc.perform(get("/api/v1/orders/{id}/receipt", orderId))
                .andExpect(status().isConflict())
                .andExpect(content().json(fixtures.get("errors").get("unpaidReceipt").toString(), true));

        MvcResult replayDecline = pay(orderId, "payment-decline-0001", "DECLINE");
        assertThat(replayDecline.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(replayDecline)).isEqualTo(declinedBody);

        MvcResult conflictingOutcome = pay(orderId, "payment-decline-0001", "APPROVE");
        assertThat(conflictingOutcome.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(conflictingOutcome).get("code").asText()).isEqualTo("IDEMPOTENCY_KEY_REUSED");

        MvcResult approved = pay(orderId, "payment-approve-0001", "APPROVE");
        assertThat(approved.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(approved).get("outcome").asText()).isEqualTo("APPROVED");
        assertThat(json(approved).get("order").get("status").asText()).isEqualTo("PAID");
        assertThat(stock("cappuccino")).isEqualTo(8);
        assertThat(stock("croissant")).isEqualTo(7);
    }

    @Test
    void approvalDeductsInventoryOnceAndAllRetriesAreHarmless() throws Exception {
        JsonNode created = createOrder("create-order-0010", fixtures.get("createOrderRequest"));
        String orderId = created.get("id").asText();

        MvcResult first = pay(orderId, "payment-approve-0010", "APPROVE");
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        JsonNode approved = json(first);
        assertThat(approved.get("outcome").asText()).isEqualTo("APPROVED");
        assertThat(approved.get("order").get("status").asText()).isEqualTo("PAID");
        String paidAt = approved.get("order").get("paidAt").asText();
        assertThat(paidAt).isNotBlank();
        assertThat(stock("cappuccino")).isEqualTo(8);
        assertThat(stock("croissant")).isEqualTo(7);

        MvcResult sameKey = pay(orderId, "payment-approve-0010", "APPROVE");
        assertThat(sameKey.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(sameKey)).isEqualTo(approved);

        MvcResult differentKey = pay(orderId, "payment-approve-0011", "APPROVE");
        assertThat(differentKey.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(differentKey).get("order").get("paidAt").asText()).isEqualTo(paidAt);
        assertThat(stock("cappuccino")).isEqualTo(8);
        assertThat(stock("croissant")).isEqualTo(7);

        MvcResult newerDeclineKey = pay(orderId, "payment-decline-0012", "DECLINE");
        assertThat(newerDeclineKey.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(newerDeclineKey).get("outcome").asText()).isEqualTo("APPROVED");
        assertThat(json(newerDeclineKey).get("order").get("paidAt").asText()).isEqualTo(paidAt);
        assertThat(stock("cappuccino")).isEqualTo(8);
        assertThat(stock("croissant")).isEqualTo(7);

        JsonNode replayedCreate = createOrder("create-order-0010", fixtures.get("createOrderRequest"));
        assertThat(replayedCreate).isEqualTo(created);
        mockMvc.perform(get("/api/v1/orders/{id}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));
        assertThat(orderCount()).isEqualTo(1);
    }

    @Test
    void multiItemStockFailureRollsBackAllDeductionsAndFailedKeyCanBeRetried() throws Exception {
        JsonNode created = createOrder("create-order-0020", fixtures.get("createOrderRequest"));
        String orderId = created.get("id").asText();

        jdbcTemplate.update("UPDATE menu_items SET available_stock = 0 WHERE id = 'croissant'");

        MvcResult failed = pay(orderId, "payment-rollback-0001", "APPROVE");
        assertThat(failed.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(failed)).isEqualTo(fixtures.get("errors").get("insufficientStock"));
        assertThat(stock("cappuccino")).isEqualTo(10);
        assertThat(stock("croissant")).isZero();
        mockMvc.perform(get("/api/v1/orders/{id}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
        mockMvc.perform(get("/api/v1/orders/{id}/receipt", orderId))
                .andExpect(status().isConflict());

        jdbcTemplate.update("UPDATE menu_items SET available_stock = 1 WHERE id = 'croissant'");
        MvcResult retried = pay(orderId, "payment-rollback-0001", "APPROVE");
        assertThat(retried.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(retried).get("order").get("status").asText()).isEqualTo("PAID");
        assertThat(stock("cappuccino")).isEqualTo(8);
        assertThat(stock("croissant")).isZero();
    }

    @Test
    void receiptContainsThePaidSnapshot() throws Exception {
        JsonNode created = createOrder("create-order-0013", fixtures.get("createOrderRequest"));
        String orderId = created.get("id").asText();
        JsonNode approved = json(pay(orderId, "payment-approve-0013", "APPROVE"));
        String paidAt = approved.get("order").get("paidAt").asText();

        mockMvc.perform(get("/api/v1/orders/{id}/receipt", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value("C-1001"))
                .andExpect(jsonPath("$.customerName").value("Alex"))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.subtotalMinor").value(1250))
                .andExpect(jsonPath("$.discountMinor").value(100))
                .andExpect(jsonPath("$.totalMinor").value(1150))
                .andExpect(jsonPath("$.paidAt").value(paidAt))
                .andExpect(jsonPath("$.lines[0].itemId").value("cappuccino"))
                .andExpect(jsonPath("$.lines[1].itemId").value("croissant"));
    }

    @Test
    void priceAndOfferSnapshotDoesNotChangeAfterCatalogueChanges() throws Exception {
        JsonNode original = createOrder("create-order-0014", fixtures.get("createOrderRequest"));
        String orderId = original.get("id").asText();

        jdbcTemplate.update("UPDATE menu_items SET price_minor = 500 WHERE id = 'cappuccino'");
        jdbcTemplate.update("UPDATE menu_items SET price_minor = 400 WHERE id = 'croissant'");
        jdbcTemplate.update("UPDATE combo_offers SET bundle_price_minor = 600 WHERE id = 'coffee-pastry'");

        mockMvc.perform(get("/api/v1/orders/{id}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].unitPriceMinor").value(450))
                .andExpect(jsonPath("$.lines[1].unitPriceMinor").value(350))
                .andExpect(jsonPath("$.subtotalMinor").value(1250))
                .andExpect(jsonPath("$.discountMinor").value(100))
                .andExpect(jsonPath("$.totalMinor").value(1150));

        JsonNode approved = json(pay(orderId, "payment-approve-0014", "APPROVE"));
        String paidAt = approved.get("order").get("paidAt").asText();
        mockMvc.perform(get("/api/v1/orders/{id}/receipt", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotalMinor").value(1250))
                .andExpect(jsonPath("$.discountMinor").value(100))
                .andExpect(jsonPath("$.totalMinor").value(1150))
                .andExpect(jsonPath("$.paidAt").value(paidAt));

        JsonNode repriced = createOrder("create-order-0015", fixtures.get("createOrderRequest"));
        assertThat(repriced.get("orderNumber").asText()).isEqualTo("C-1002");
        assertThat(repriced.get("subtotalMinor").asLong()).isEqualTo(1400);
        assertThat(repriced.get("discountMinor").asLong()).isEqualTo(300);
        assertThat(repriced.get("totalMinor").asLong()).isEqualTo(1100);
    }

    @Test
    void ownerPaidQueueRequiresAuthenticationAndUsesStableOrdering() throws Exception {
        mockMvc.perform(get("/api/v1/owner/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Basic realm=\"coffee-shop-owner\""))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/owner/orders")
                        .with(httpBasic(OWNER_USERNAME, "wrong-password")))
                .andExpect(status().isUnauthorized());

        JsonNode first = createOrder("create-order-0016", fixtures.get("createOrderRequest"));
        JsonNode second = createOrder("create-order-0017", fixtures.get("createOrderRequest"));
        JsonNode pending = createOrder("create-order-0018", fixtures.get("createOrderRequest"));
        pay(first.get("id").asText(), "payment-approve-0016", "APPROVE");
        pay(second.get("id").asText(), "payment-approve-0017", "APPROVE");

        jdbcTemplate.update("UPDATE orders SET paid_at = TIMESTAMP '2026-11-03 08:01:10' WHERE order_number = ?", "C-1001");
        jdbcTemplate.update("UPDATE orders SET paid_at = TIMESTAMP '2026-11-03 08:01:10' WHERE order_number = ?", "C-1002");

        mockMvc.perform(get("/api/v1/owner/orders?status=PAID")
                        .with(httpBasic(OWNER_USERNAME, OWNER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders.length()").value(2))
                .andExpect(jsonPath("$.orders[0].orderNumber").value("C-1001"))
                .andExpect(jsonPath("$.orders[1].orderNumber").value("C-1002"))
                .andExpect(jsonPath("$.orders[0].id").value(first.get("id").asText()))
                .andExpect(jsonPath("$.orders[1].id").value(second.get("id").asText()));

        jdbcTemplate.update("UPDATE orders SET paid_at = TIMESTAMP '2026-11-03 08:00:00' WHERE order_number = ?", "C-1002");

        mockMvc.perform(get("/api/v1/owner/orders")
                        .with(httpBasic(OWNER_USERNAME, OWNER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders[0].orderNumber").value("C-1002"))
                .andExpect(jsonPath("$.orders[1].orderNumber").value("C-1001"));

        mockMvc.perform(get("/api/v1/owner/orders")
                        .param("status", "OPEN")
                        .with(httpBasic(OWNER_USERNAME, OWNER_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_ORDER_STATUS"));

        mockMvc.perform(get("/api/v1/owner/orders")
                        .with(httpBasic(OWNER_USERNAME, OWNER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders.length()").value(2));
        assertThat(pending.get("id").asText()).isNotBlank();
    }

    @Test
    void invalidPaymentBodyAndUnknownOrderAreRejected() throws Exception {
        JsonNode created = createOrder("create-order-0019", fixtures.get("createOrderRequest"));

        mockMvc.perform(post("/api/v1/orders/{id}/payments/mock", created.get("id").asText())
                        .header("Idempotency-Key", "payment-unknown-0001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"MAYBE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        mockMvc.perform(post("/api/v1/orders/{id}/payments/mock", UUID.randomUUID())
                        .header("Idempotency-Key", "payment-unknown-0002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentRequest("APPROVE").toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }
}
