# Coffee Shop Order & Checkout API

A Spring Boot implementation of the senior backend Order and Checkout slice. It is one modular monolithic HTTP API backed by a transactional embedded database, with server-authoritative pricing, a 1+1 bundle offer, idempotent order creation and payment, concurrency-safe stock deduction, receipts, and an owner-only paid-order queue.

The baseline contract is [`openapi-draft.yaml`](openapi-draft.yaml); the contract implemented here is [`docs/openapi.yaml`](docs/openapi.yaml). The fixed seed and example payloads follow [`reference_fixtures.json`](reference_fixtures.json), which is also copied into the test resources for fixture assertions.

## Stack and compatibility

| Item | Version / choice |
| --- | --- |
| Java | **8** — `C:\Program Files\Java\jdk1.8.0_201` locally |
| Build | Maven Wrapper pinned to Maven **3.9.16** |
| Framework | **Spring Boot 2.7.18** (Java 8 is the constraint; Boot 3 requires Java 17+) |
| Persistence | Spring Data JPA / Hibernate 5.6, H2 2.1 file database, Flyway 8.5 |
| Security | Spring Security 5.7 HTTP Basic, BCrypt, owner role |
| Money | `long` minor units only; no floating-point arithmetic |

Spring Boot 2.7.18 is the final 2.7 release and is outside open-source support. That is a deliberate consequence of choosing Java 8; see [`docs/design.md`](docs/design.md) for the trade-off and production paths.

## Do I need to install Maven?

**No.** The repository includes the Maven Wrapper (`mvnw`, `mvnw.cmd`, and `.mvn/wrapper/maven-wrapper.properties`). On the first run the wrapper downloads Maven 3.9.16 into the user's Maven cache and then uses it to build the project. A system Maven installation is not required.

What the person cloning the repository does need:

- **JDK 8** (a full JDK with `javac`, not just a JRE) to build/run from source, plus internet access for the first wrapper and dependency download.
- Or **Docker Desktop/Engine** only, if starting the supplied image with Compose. That path does not require JDK or Maven on the host.
- The wrapper's executable bit (`chmod +x mvnw`) on Linux/macOS if it was lost while copying files.

Check the JDK first:

```powershell
java -version
# Should report 1.8.0_201 (or another Java 8 JDK)
```

If `JAVA_HOME` points to another Java version, set it for the current shell.

## Run locally

Prerequisites: JDK 8 and network access for the first Maven wrapper/dependency download. No separate database is needed.

PowerShell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk1.8.0_201'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

POSIX shell:

```bash
export JAVA_HOME=/path/to/jdk8
./mvnw test
./mvnw spring-boot:run
```

The service starts at `http://localhost:8080`. Health check: `GET /actuator/health`. The H2 database is written to `./data/coffee`; delete `./data` to start from a clean seeded database. Flyway runs `src/main/resources/db/migration/V1__init.sql` on startup.

Build and run the executable jar:

```powershell
.\mvnw.cmd -DskipTests package
java -jar target\coffee-shop-backend-1.0.0.jar
```

The test suite is also runnable with the checked-in Maven wrapper; it does not require Docker.

### Single-command alternative when Docker is not practical

The Docker path below is preferred. When Docker is unavailable, the repository also provides one-command launchers that set Java 8 and invoke the checked-in Maven Wrapper:

```bat
start.cmd
```

```powershell
.\start.cmd
```

```bash
sh start.sh
```

`start.cmd` uses an already-set `JAVA_HOME`; if it is unset, it falls back to the local JDK path `C:\Program Files\Java\jdk1.8.0_201`. `start.sh` requires `JAVA_HOME` to point at a JDK 8 installation. These scripts compile and start the application with the Maven Wrapper, so the only prerequisite is JDK 8 (plus first-run network access for the Maven distribution and dependencies). Docker is not required.

## Docker

Docker artifacts use a Java 8 JDK build stage and Java 8 JRE runtime image. The H2 database lives in a named volume.

```bash
docker compose up --build
```

Then use `http://localhost:8080`. Stop with `docker compose down`; `docker compose down -v` also removes the database volume. A Dockerfile health check calls the actuator health endpoint.

> Environment note: the development environment used for this submission did not have a Docker engine. The Maven tests and a local Java 8 HTTP smoke run were executed; the Docker build/compose files were not executed here. If Docker is available, the Compose path above is the intended single-command startup.

## Local demo credentials

The owner queue uses HTTP Basic. The local demo account is:

- Username: `owner`
- Password: `coffee-demo-2026`

Only the BCrypt hash is stored in configuration. Override `OWNER_USERNAME` and `OWNER_PASSWORD_HASH` in every non-local environment; do not put the demo password into a shared deployment. The default hash is for local demonstration only. Generate a replacement with Spring Security's `BCryptPasswordEncoder` (or an equivalent BCrypt implementation).

```bash
curl -u owner:coffee-demo-2026 http://localhost:8080/api/v1/owner/orders
```

## API examples

Run these against a fresh database for the example order number `C-1001`.

### Menu

```bash
curl -s http://localhost:8080/api/v1/menu
```

### Create an order

`Idempotency-Key` is required and must be 8–128 characters. The example is the reference cart: 2 Cappuccinos + 1 Croissant, subtotal 1,250, discount 100, total 1,150.

```bash
curl -s -X POST http://localhost:8080/api/v1/orders \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-create-0001' \
  -d '{
    "customerName": "Alex",
    "items": [
      {"itemId": "cappuccino", "quantity": 2},
      {"itemId": "croissant", "quantity": 1}
    ]
  }'
```

Save the returned `id` as `ORDER_ID`:

```bash
ORDER_ID=<returned-order-id>
curl -s http://localhost:8080/api/v1/orders/$ORDER_ID
```

Repeating the same request with the same key and payload returns the stored 201 response and creates no second order. Reusing the key with a different payload returns 409 `IDEMPOTENCY_KEY_REUSED`. Create retries replay the original creation snapshot even if the paid state has changed since; use `GET /api/v1/orders/{id}` for current state.

### Pay, decline, approve and retry

```bash
# Declines are non-destructive: the order stays pending and stock is unchanged.
curl -s -X POST http://localhost:8080/api/v1/orders/$ORDER_ID/payments/mock \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-payment-decline-0001' \
  -d '{"outcome":"DECLINE"}'

# The first approval deducts stock atomically. Retrying with the same key replays the result.
curl -s -X POST http://localhost:8080/api/v1/orders/$ORDER_ID/payments/mock \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-payment-approve-0001' \
  -d '{"outcome":"APPROVE"}'
```

A new payment key against an already `PAID` order is a harmless `APPROVED` replay and does not deduct stock again. A payment key already used with a different outcome or order returns 409.

### Receipt

```bash
curl -s http://localhost:8080/api/v1/orders/$ORDER_ID/receipt
```

The receipt is available only after payment. An unpaid order returns 409 `ORDER_NOT_PAID`.

### Owner paid queue

```bash
curl -s -u owner:coffee-demo-2026 \
  'http://localhost:8080/api/v1/owner/orders?status=PAID'
```

Orders are sorted by `paidAt` ascending, then `orderNumber` ascending. Only `PAID` is supported in this slice; another status returns 400. Missing or invalid credentials return 401 with `WWW-Authenticate` and a machine-readable error body.

### Error examples

```json
{"code":"INSUFFICIENT_STOCK","message":"Requested quantity is not available."}
```

```json
{"code":"ORDER_NOT_PAID","message":"Receipt is available only after confirmed payment."}
```

```json
{"code":"IDEMPOTENCY_KEY_REUSED","message":"Key has already been used with a different request body."}
```

## Configuration

Useful Spring Boot standard environment overrides:

| Environment variable | Purpose |
| --- | --- |
| `SERVER_PORT` | HTTP port, default 8080 |
| `SPRING_DATASOURCE_URL` | H2 JDBC URL; default is the local file database |
| `OWNER_USERNAME` | Owner Basic-auth username, default `owner` |
| `OWNER_PASSWORD_HASH` | BCrypt owner password hash; the default is the local demo hash |
| `JAVA_OPTS` | JVM options in the Docker entrypoint |

`application.yml` sets `spring.jpa.hibernate.ddl-auto=validate`; Flyway is the schema authority. H2 console is disabled. The public actuator surface is limited to health/info, with health details hidden. Owner credentials, password hashes, Authorization headers and payment request bodies are not logged.

## Design summary

The full design note is [`docs/design.md`](docs/design.md). The main decisions:

- **Price snapshot:** order lines store item name, unit price, quantity, line total and the computed subtotal/discount/total. Later menu or offer changes do not alter existing orders or receipts.
- **Transaction boundary:** order creation inserts the order, lines and idempotency record in one transaction. Payment locks the order row, conditionally deducts stock, changes state and stores the idempotency result in one transaction. A failed payment rolls back all stock updates.
- **Concurrency:** payments for the same order are serialized by `SELECT ... FOR UPDATE`; different orders contesting inventory are resolved by conditional `UPDATE ... WHERE available_stock >= quantity` statements. H2 runs in single-process, `READ_COMMITTED` mode, so this slice is not a multi-instance database design.
- **Available stock vs. reservation:** creation checks that requested quantities are currently available but deliberately does not reserve them. The last item can be referenced by two pending orders; only one payment can succeed.
- **Idempotency:** keys are scoped by operation; completed 2xx responses are stored and replayed with their original status/body; different payloads conflict; only 2xx outcomes are cached. Keys have no TTL in this assessment and this is documented as a production follow-up.
- **State machine:** `PENDING_PAYMENT` and `PAID` only. `DECLINE` is non-destructive. `PAID` is terminal; a new payment key after payment is an approved no-op.
- **Receipts:** a receipt is a projection of the immutable paid order, not a second mutable data store.
- **Security:** HTTP Basic only on `/api/v1/owner/**`; BCrypt hash in configuration; JSON security errors; no owner information in customer responses.

## Tests

The suite contains **22 tests**:

- `PricingCalculatorTest`: reference cart, multiple bundle pairs, one-sided carts, non-saving bundles, overlapping offers.
- `OrderApiIntegrationTest`: exact fixture menu, order creation and price snapshot, validation and stock rejection, create replay and payload conflict, decline and later approval, payment retry safety, multi-item stock-failure rollback, receipt availability/content, catalogue changes not affecting history, owner authentication and deterministic queue ordering.
- `OrderConcurrencyIntegrationTest`: two orders racing for the last Cookie, plus concurrent identical create requests producing one persisted order.

```powershell
.\mvnw.cmd test
```

The H2 test database is reset before every test, including the order-number sequence. The concurrency tests use a start latch and worker threads against separate transactions. The owner queue uses database updates to create a paid-time tie and then a reversed paid-time order, proving both the primary and tie-break sort.

## Contract and supported scope

Implemented operations:

- `GET /api/v1/menu`
- `POST /api/v1/orders` (required `Idempotency-Key`)
- `GET /api/v1/orders/{id}`
- `POST /api/v1/orders/{id}/payments/mock` (required `Idempotency-Key`)
- `GET /api/v1/orders/{id}/receipt`
- `GET /api/v1/owner/orders?status=PAID` (Basic owner auth)

The final contract adds only a compatible 400 response to the owner queue for an unsupported `status`. Request and success schemas otherwise follow the supplied draft. The implementation also documents its idempotency replay semantics and terminal paid-state behavior in the parameter/payment descriptions.

## Submission checklist

This submission is for the **Backend Engineer — Senior** track and implements the assigned Order and Checkout slice.

| Required item | Delivered artifact |
| --- | --- |
| Source code | `src/main/java`, `pom.xml`, Maven Wrapper |
| OpenAPI contract used | [`docs/openapi.yaml`](docs/openapi.yaml) |
| Database schema / migration | [`V1__init.sql`](src/main/resources/db/migration/V1__init.sql) |
| Automated tests | `src/test/java`, `src/test/resources`; **22 tests** |
| Design note | [`docs/design.md`](docs/design.md) |
| README and sample HTTP requests | this file |
| Reproducible startup | Maven Wrapper, [Dockerfile](Dockerfile), [compose.yaml](compose.yaml), [start.cmd](start.cmd), [start.sh](start.sh) |
| Explicit assumptions and limitations | section below and the design note |
| Third-party and AI-assisted development disclosure | section below |

## Assumptions and limitations

- No customer or owner UI, menu/category administration, offer administration, daily report, refunds, cancellations, tipping, tax, BOM or multi-store support.
- Payment is the deterministic mock specified by the exercise, not a real payment provider. Asynchronous provider callbacks, reservation expiry and outbox/inbox processing are future work; see the design note.
- H2 is an embedded single-process file database. It is acceptable for the assessment and its transaction behavior is explained; multi-instance deployment needs a server database and operational review.
- Order creation validates current availability but does not hold stock. Orders can become unfillable if another order pays first; that is handled atomically at payment.
- Only successful 2xx business responses are cached for idempotency. Failed 4xx requests do not reserve a key and may be retried/fixed with the same key.
- Idempotency rows have no retention/purge in this slice. A production policy is required.
- Spring Boot 2.7.18 is used because the requested runtime is Java 8; it is the final 2.7 release and is outside open-source support.
- Docker files were supplied but not executed in this environment because no Docker engine was installed. The local Maven/JDK 8 tests and HTTP smoke run are the verified path.

## Project layout

```text
pom.xml, mvnw, mvnw.cmd        Maven build and wrapper
start.cmd, start.sh            one-command local startup without Docker
src/main/java/.../menu          catalogue, pricing inputs, atomic inventory
src/main/java/.../ordering      order, payment, pricing, idempotency, receipts
src/main/java/.../owner         paid-order queue endpoint
src/main/java/.../security      HTTP Basic and JSON security handlers
src/main/java/.../shared        error model, handler, hashing
src/main/resources/db/migration Flyway schema and seed data
src/test/java                   unit, API, security and concurrency tests
docs/openapi.yaml               final contract
docs/design.md                  design decisions and limits
Dockerfile, compose.yaml         Java 8 container startup
```

## Third-party and AI-assisted development disclosure

### Third-party components

The implementation is composed with open-source runtime and test components resolved through Maven and Maven Central; no third-party application source code was copied into this repository. The main components are:

- **Spring Boot 2.7.18 / Spring Framework 5.3 / Spring Security 5.7**: web layer, dependency injection, security and configuration.
- **Spring Data JPA 2.7 / Hibernate ORM 5.6**: persistence mapping; **H2 2.1**: embedded transactional database; **Flyway 8.5**: schema migration.
- **Jackson 2.13**: JSON serialization; **Apache Tomcat 9.0**: embedded servlet container.
- **Actuator / Micrometer**: health endpoint and runtime diagnostics.
- **JUnit 5, Mockito, AssertJ, Spring Security Test**: automated testing.
- **Maven 3.9.16 (downloaded by the checked-in Maven Wrapper)**: build tooling.

These components remain under their respective open-source licenses; they are not claimed as original work. The supplied assessment DOCX, `openapi-draft.yaml` and `reference_fixtures.json` are provided case materials used as inputs, not third-party implementation code. The service does not call an external payment gateway, SaaS API, identity provider or other runtime third-party service; payment is deterministically simulated as required by the exercise.

### AI assistance

- **AI tool used:** DeepSeek Harness AI coding agent (DeepSeek-V4.1-Flash model) in this working session.
- **Scope of assistance:** generated and refined the Java implementation, Flyway schema/seed data, automated tests, Docker files and documentation; ran the JDK 8 Maven test suite and a local HTTP smoke verification.
- **Human accountability:** the human candidate remains responsible for independently reviewing the generated code, tests and design, verifying the claims, and being able to explain every part before submission or the live discussion. AI-generated material has not been represented as having been independently reviewed on the candidate's behalf.
- **No runtime AI:** the delivered service does not invoke an AI model or external AI service.
