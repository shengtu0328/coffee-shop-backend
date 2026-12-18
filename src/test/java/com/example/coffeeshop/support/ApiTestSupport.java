package com.example.coffeeshop.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

public abstract class ApiTestSupport {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Value("classpath:fixtures/reference_fixtures.json")
    private Resource fixtureResource;

    protected JsonNode fixtures;

    @BeforeEach
    void loadFixtures() throws IOException {
        fixtures = objectMapper.readTree(fixtureResource.getInputStream());
    }

    protected ObjectNode orderRequest(String customerName, Object... itemIdQuantityPairs) {
        ObjectNode request = objectMapper.createObjectNode();
        request.put("customerName", customerName);
        ArrayNode items = request.putArray("items");
        for (int index = 0; index < itemIdQuantityPairs.length; index += 2) {
            ObjectNode item = items.addObject();
            item.put("itemId", (String) itemIdQuantityPairs[index]);
            item.put("quantity", ((Number) itemIdQuantityPairs[index + 1]).intValue());
        }
        return request;
    }

    protected ObjectNode paymentRequest(String outcome) {
        ObjectNode request = objectMapper.createObjectNode();
        request.put("outcome", outcome);
        return request;
    }

    protected MvcResult postOrder(String idempotencyKey, JsonNode body) throws Exception {
        return mockMvc.perform(post("/api/v1/orders")
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString()))
                .andReturn();
    }

    protected JsonNode createOrder(String idempotencyKey, JsonNode body) throws Exception {
        MvcResult result = postOrder(idempotencyKey, body);
        assertThat(result.getResponse().getStatus())
                .as("create-order response body: " + result.getResponse().getContentAsString())
                .isEqualTo(201);
        return json(result);
    }

    protected MvcResult pay(String orderId, String idempotencyKey, String outcome) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/{orderId}/payments/mock", orderId)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(paymentRequest(outcome).toString()))
                .andReturn();
    }

    protected JsonNode json(MvcResult result) throws IOException {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    protected int stock(String itemId) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT available_stock FROM menu_items WHERE id = ?", Integer.class, itemId);
        return value == null ? -1 : value;
    }

    protected int orderCount() {
        Integer value = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);
        return value == null ? -1 : value;
    }
}
