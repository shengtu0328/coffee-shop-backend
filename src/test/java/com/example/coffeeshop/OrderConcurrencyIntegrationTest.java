package com.example.coffeeshop;

import com.example.coffeeshop.support.ApiTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/reset-db.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrderConcurrencyIntegrationTest extends ApiTestSupport {

    @Test
    void lastItemRaceAllowsAtMostOnePurchaseAndNeverNegativeStock() throws Exception {
        jdbcTemplate.update("UPDATE menu_items SET available_stock = 1 WHERE id = 'cookie'");
        final JsonNode first = createOrder("race-create-0001", orderRequest("First", "cookie", 1));
        final JsonNode second = createOrder("race-create-0002", orderRequest("Second", "cookie", 1));
        assertThat(stock("cookie")).isEqualTo(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            final CountDownLatch start = new CountDownLatch(1);
            List<Future<MvcResult>> futures = new ArrayList<Future<MvcResult>>();
            futures.add(executor.submit(new Callable<MvcResult>() {
                @Override
                public MvcResult call() throws Exception {
                    start.await();
                    return pay(first.get("id").asText(), "race-pay-0001", "APPROVE");
                }
            }));
            futures.add(executor.submit(new Callable<MvcResult>() {
                @Override
                public MvcResult call() throws Exception {
                    start.await();
                    return pay(second.get("id").asText(), "race-pay-0002", "APPROVE");
                }
            }));
            start.countDown();

            int approved = 0;
            int rejectedForStock = 0;
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(30, TimeUnit.SECONDS);
                int status = result.getResponse().getStatus();
                JsonNode body = json(result);
                if (status == 200) {
                    approved++;
                    assertThat(body.get("outcome").asText()).isEqualTo("APPROVED");
                    assertThat(body.get("order").get("status").asText()).isEqualTo("PAID");
                } else {
                    assertThat(status).isEqualTo(409);
                    assertThat(body.get("code").asText()).isEqualTo("INSUFFICIENT_STOCK");
                    rejectedForStock++;
                }
            }

            assertThat(approved).isEqualTo(1);
            assertThat(rejectedForStock).isEqualTo(1);
            assertThat(stock("cookie")).isZero();
            assertThat(orderCount()).isEqualTo(2);
            Integer paidOrders = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM orders WHERE status = 'PAID'", Integer.class);
            assertThat(paidOrders).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentIdenticalCreateRequestsProduceOneOrderAndConsistentResponses() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            final CountDownLatch start = new CountDownLatch(1);
            final JsonNode body = fixtures.get("createOrderRequest");
            List<Future<MvcResult>> futures = new ArrayList<Future<MvcResult>>();
            for (int index = 0; index < 2; index++) {
                futures.add(executor.submit(new Callable<MvcResult>() {
                    @Override
                    public MvcResult call() throws Exception {
                        start.await();
                        return postOrder("concurrent-create-0001", body);
                    }
                }));
            }
            start.countDown();

            List<JsonNode> responses = new ArrayList<JsonNode>();
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(30, TimeUnit.SECONDS);
                assertThat(result.getResponse().getStatus())
                        .as(result.getResponse().getContentAsString())
                        .isEqualTo(201);
                responses.add(json(result));
            }

            assertThat(responses.get(0).get("id").asText())
                    .isEqualTo(responses.get(1).get("id").asText());
            assertThat(responses.get(0).get("orderNumber").asText())
                    .isEqualTo(responses.get(1).get("orderNumber").asText());
            assertThat(orderCount()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }
}
