# Design notes

## Scope and runtime

This service implements the Order and Checkout slice of the shared coffee-shop case as a modular monolith. It provides the six required HTTP operations, with the committed contract in [`openapi.yaml`](openapi.yaml).

The requested runtime is **Java 8** (`C:\Program Files\Java\jdk1.8.0_201` locally). Spring Boot 3 requires Java 17+, so the implementation uses the final Spring Boot 2.7 line, **2.7.18**, with Spring Framework 5.3, Spring Security 5.7, Hibernate 5.6, Jackson 2.13, Flyway 8.5 and H2 2.1. Java 8 APIs and `javax.*` packages are used throughout; there are no records, `var`, text blocks or `List.of` calls. Spring Boot 2.7 is out of open-source support, which is a deliberate consequence of the Java 8 constraint. Moving to Spring Boot 3 would require Java 17+.

## Module layout

The application is one deployable unit, divided by business capability rather than by technical layer:

| Package | Responsibility |
| --- | --- |
| `menu` | Categories, sellable items, active combo offers, authoritative prices and stock, and the atomic stock decrement operation. |
| `ordering` | Order aggregate, pricing snapshot, create/get/receipt queries, mock payment state transition, and idempotency records. |
| `owner` | Read-only paid-order queue HTTP adapter. |
| `security` | Stateless HTTP Basic owner authentication and JSON 401/403 responses. |
| `shared` | `ApiError`, error codes, global exception mapping, hashing and UTC clock. |

`OrderService` depends on `MenuCatalog` for a read-only catalog snapshot and on `PricingCalculator` for pure integer pricing. `PaymentService` depends on `InventoryService` for conditional stock updates. The HTTP controllers only translate between HTTP and the application services. No controller owns a transaction or pricing rule.

## Persistence and seed data

Flyway migration `src/main/resources/db/migration/V1__init.sql` is the schema and seed source. Hibernate is configured with `ddl-auto=validate`; it does not create or silently alter tables.

Tables:

- `categories`, `menu_items`, `combo_offers`: seeded catalogue and simple integer inventory. Prices and stock have non-negative checks.
- `orders`: one immutable customer/price snapshot per order, including status, currency, subtotal, discount, total, `created_at` and nullable `paid_at`.
- `order_lines`: order-time item name, unit price, quantity and line total. The order-line relationship has a line index and unique item-per-order constraint.
- `idempotency_records`: operation scope, client key, normalized request hash, stored response status/JSON and optional order reference, with a unique `(scope, idempotency_key)` constraint.
- `order_number_seq`: starts at 1001, so the first `C-` order number is `C-1001`.

The seed matches `reference_fixtures.json` exactly: USD; Beverages and Bakery; Cappuccino (450, stock 10), Croissant (350, stock 8), Cookie (250, stock 12); and the active Cappuccino + Croissant offer at 700. H2 runs from `./data/coffee` locally and from `/app/data/coffee` in the container, with a named volume in Compose. The database file is intentionally excluded from source control.

A receipt is a read-only projection of the immutable paid order (order number, customer, lines and totals saved at creation, and `paid_at`). There is no separate receipt table that could drift from the order.

## Transaction boundaries

### Order creation

`OrderService.createOrder` performs the idempotency lookup first. If a record exists, it compares the normalized request hash and returns the stored response. If no record exists, a `TransactionTemplate` starts one transaction that:

1. validates duplicate lines and checks that every item exists and has enough current stock;
2. reads active offers and calculates subtotal, discount and total with `long` arithmetic;
3. allocates the next order number, inserts the order and all lines;
4. serializes the response into a new idempotency record in the same transaction.

Stock is **checked but not reserved or decremented** at creation. Two pending orders can therefore both refer to the last unit; the payment transaction is the authority that decides which one gets it. A stock or validation failure rolls back the complete transaction, leaving no order or idempotency record.

If two concurrent requests use the same create key, the unique idempotency constraint lets at most one transaction commit. The other transaction is rolled back; the service then reads the winner's record, confirms the request hash and returns its stored response. A different hash returns `409 IDEMPOTENCY_KEY_REUSED`. Database constraint failures that are not explained by an idempotency winner are not swallowed.

### Payment

`PaymentService.pay` starts one transaction and:

1. selects the order with `PESSIMISTIC_WRITE` (a database row lock);
2. looks up the payment idempotency record for the key;
3. for `PENDING_PAYMENT` + `APPROVE`, deducts each line's quantity, sets `status=PAID` and `paid_at`, and writes the idempotency response;
4. for `PENDING_PAYMENT` + `DECLINE`, writes a declined response without changing inventory;
5. for `PAID` + a new key, writes an approved response without touching inventory.

Stock changes use a conditional update:

```sql
update menu_items
set available_stock = available_stock - :quantity
where id = :itemId and available_stock >= :quantity
```

Quantities are grouped by item and updated in item-ID order. A result count of zero raises `INSUFFICIENT_STOCK` and the whole transaction, including earlier item updates, rolls back. All order state, stock changes and idempotency writes commit together. The inventory table also has a non-negative check.

H2 is used in its transactional MVStore mode with `READ_COMMITTED`. The order row lock serialises competing payment attempts for the same order; conditional updates serialise competing payments that touch the same inventory rows. H2 is a single-process embedded database: it is suitable for this reproducible assessment slice, but not for multiple application instances sharing one file. A production deployment should move the same SQL transaction and locking model to a server database such as PostgreSQL and measure isolation under that database's lock behavior.

## Pricing and price snapshots

`PricingCalculator` is pure and uses only `long` minor units. It first computes each line total and the subtotal. For every active offer it consumes only the still-unallocated quantities of both items, calculates `min(remaining(A), remaining(B))` eligible bundles, and adds a positive per-bundle saving. This matters even though the seed contains one offer: it enforces the shared rule that an item unit can be discounted at most once if offers are later extended to overlap. Offer order is the catalogue order. A bundle whose price is not below the regular pair price produces no discount, and total discount is capped at the subtotal.

Prices, item names and offer effects are copied into the order at creation. Payment and receipt read the order's stored numbers, never current catalogue prices. Tests change catalogue prices and the offer bundle price after creating an order to prove both the historical order and its receipt remain unchanged, while a new order uses the new values.

## Idempotency lifecycle

- Keys must be 8–128 characters and are required on order creation and mock payment. Missing keys are HTTP 400 `IDEMPOTENCY_KEY_REQUIRED`; malformed lengths are `400 INVALID_IDEMPOTENCY_KEY`.
- Rows are scoped by operation (`CREATE_ORDER` or `PAYMENT`) and key. A payment key is global within the payment operation and its fingerprint includes the target order, so using it against a different order is a key/payload conflict.
- Request fingerprints are SHA-256 over a canonical representation. Creation uses the trimmed customer name and sorted item lines, making JSON object order and item-line order irrelevant while keeping quantity, item or customer changes significant. Payment uses the order ID and requested outcome.
- Completed `2xx` responses are stored and replayed exactly, including the original status and body. A create retry after the order has been paid therefore returns the original `PENDING_PAYMENT` creation snapshot; `GET /api/v1/orders/{id}` is the authoritative current state. A same-key payment retry returns its prior result. This is why the contract calls the stored response the "prior result".
- Same key plus different fingerprint is a conflict, checked before any state transition or stock movement. This includes a different payment outcome or a different order.
- Failed `4xx` operations are not stored. This lets a client retry an order after stock is replenished, or after a transient failure, with the same key. It also means a failed request does not reserve the key. This trade-off is documented rather than hidden.
- Records have no TTL in this assessment. A production service would need a retention/purge policy, index maintenance and a decision on whether to cache `4xx` results. Do not blindly set a short TTL without considering retry windows.
- Idempotency-key values, response snapshots and payment request bodies are not written to application logs. H2/Hibernate may log a constraint error during a harmless concurrent-key race; the stored response is still the winner's and no duplicate business result is committed.

The state machine is:

```text
PENDING_PAYMENT --DECLINE--> PENDING_PAYMENT (no side effects)
PENDING_PAYMENT --APPROVE, stock available--> PAID (deduct once, set paidAt)
PENDING_PAYMENT --APPROVE, stock insufficient--> PENDING_PAYMENT (409, full rollback)
PAID --any new valid key--> 200 APPROVED (no state or stock change)
```

`PAID` is terminal. A new key cannot undo payment by sending `DECLINE`; the endpoint reports the authoritative approved result. A previously stored key still replays its stored result, so a retained `DECLINE` key keeps returning that historical response. Retry clients should therefore reuse the key of the operation they are retrying.

## Security

`/api/v1/owner/**` requires HTTP Basic with role `OWNER`; every customer endpoint is public as allowed by the contract. The owner password is never stored in plaintext: configuration holds a BCrypt hash, with `OWNER_PASSWORD_HASH` as an environment override. The default hash is for the local-only demo password in the README. `RestAuthenticationEntryPoint` returns the machine-readable 401 body and the `WWW-Authenticate` challenge; `RestAccessDeniedHandler` returns JSON 403. Sessions, form login, CSRF and request caching are disabled because this is a stateless JSON API. Customer responses never include owner material.

The demo Basic scheme is not a production authentication design. Use TLS and a real identity/secret management mechanism before exposing it. No request logging or debug logging of Authorization headers or passwords is enabled.

## Error mapping

`GlobalExceptionHandler` is the single HTTP translation boundary. `ApiError` always has stable `code` and `message`; optional details are omitted when absent. The error reference codes in the fixtures are used verbatim:

- `INSUFFICIENT_STOCK` / "Requested quantity is not available." → 409
- `ORDER_NOT_PAID` / "Receipt is available only after confirmed payment." → 409
- `IDEMPOTENCY_KEY_REUSED` / "Key has already been used with a different request body." → 409

Field/shape validation is 400 (`VALIDATION_ERROR` / `MALFORMED_REQUEST`), unknown items and duplicate lines are 422, unknown resources are 404, and unsupported states or stock are 409. Invalid path UUIDs become 400 `INVALID_ORDER_ID`. The final OpenAPI adds one compatible 400 response to the owner queue for a non-`PAID` status; no request or success schema is changed from the baseline.

## Test approach

`PricingCalculatorTest` covers the reference cart, multiple bundles, one-sided carts, non-saving bundles and overlapping offers. `OrderApiIntegrationTest` uses a real Spring context, real H2 transactions and MockMvc for menu/fixture equality, create snapshot, idempotency replay/conflict, validation, stock, decline/approve flows, retries, receipts, catalogue changes and owner authentication/order. `OrderConcurrencyIntegrationTest` uses a start latch and two worker threads for the last-item stock race and for concurrent identical create requests. The test database is reset before each test, including the order-number sequence.

The current environment had no Docker engine, so the Maven tests and local Java 8 HTTP run are the verified evidence; the multi-stage Dockerfile and Compose file are supplied for a Docker-capable reviewer and are not represented as locally executed.

## Deliberate exclusions

Customer/owner UIs, menu/category/offer administration, daily summary, real payment gateways, refunds/cancellations, tax/tips/BOM, multi-store and multi-instance coordination are outside this assignment slice. There is no reservation at order creation. Payment is the deterministic mock specified by the task, not a real provider integration. Moving to asynchronous provider callbacks would require an explicit `AUTHORIZING`/`PAYMENT_PENDING` state, an inbox/outbox or durable attempt log, provider event idempotency, and a separate stock reservation/expiry policy; those are intentionally not implied by the current two-state model.
