# Event-Driven Payments Demo

A compact Java 21 / Spring Boot 3 service that accepts payments over REST, publishes Kafka events, and processes them with idempotent consumers, exponential backoff, and a dead-letter topic. Built as a portfolio piece for backend interviews: the interesting parts are the failure modes, not the happy path.

## Engineering highlights

- **Idempotent ingestion.** `POST /api/v1/payments` requires an `Idempotency-Key`. A unique constraint on `payments.idempotency_key` makes concurrent retries safe; a replay returns the original payment and does not publish a second event.
- **Idempotent consumption.** The `payments.initiated` consumer records `event_id` in `processed_events` in the same database transaction as the `COMPLETED` status update. Duplicate Kafka deliveries are skipped without side effects.
- **Retry, backoff, and DLT isolation.** Transient failures retry with exponential backoff via Spring Kafka `DefaultErrorHandler`. Fatal failures and exhausted retries are published to `payments.initiated.dlt`. A dedicated DLT consumer persists the payload and error metadata, then marks the payment `FAILED`.
- **Schema as code.** Flyway owns `payments`, `processed_events`, and `dead_letter_events`, including unique constraints and indexes.
- **Operability.** Actuator health/metrics, structured logs with correlation / payment / event IDs, RFC 7807 `ProblemDetail` errors, multi-stage Docker image, and Compose for PostgreSQL 16 + Kafka KRaft.

## Architecture

```mermaid
flowchart LR
    Client["Client"] -->|"POST /api/v1/payments<br/>Idempotency-Key"| API["REST API"]
    API -->|"insert PENDING<br/>unique idempotency_key"| PG[("PostgreSQL")]
    API -->|"PaymentInitiatedEvent<br/>key = paymentId"| INIT["payments.initiated"]
    INIT --> CONS["Idempotent consumer"]
    CONS -->|"processed_events.event_id<br/>+ status update"| PG
    CONS -->|"transient failure"| RETRY["Retry + exponential backoff"]
    RETRY --> CONS
    RETRY -->|"retries exhausted"| DLT["payments.initiated.dlt"]
    CONS -->|"fatal failure"| DLT
    DLT --> DLTCONS["DLT consumer"]
    DLTCONS -->|"persist dead_letter_events<br/>mark FAILED"| PG
    CONS -->|"success: COMPLETED"| PG
    CONS -->|"PaymentCompletedEvent"| DONE["payments.completed"]
    Client -->|"GET /api/v1/payments/{id}"| API
    Client -->|"GET /api/v1/dead-letters"| API
    API --> PG
```

Payment status moves `PENDING` → `PROCESSING` → `COMPLETED`, or to `FAILED` after a fatal error or exhausted retries.

## Quickstart

Requirements: Docker Compose.

```bash
docker compose up --build
```

The API listens on [http://localhost:8080](http://localhost:8080). Health: [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health).

### Happy-path payment

```bash
curl -sS -D - -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-happy-001" \
  -d '{
    "fromAccount": "ACC-100",
    "toAccount": "ACC-200",
    "amount": 42.00,
    "currency": "USD"
  }'
```

Copy the `id` from the `201 Created` response, then poll until `COMPLETED`:

```bash
curl -sS http://localhost:8080/api/v1/payments/<PAYMENT_ID>
```

### Duplicate Idempotency-Key replay

Send the same request again with the same key. The API returns `200 OK` and the original payment; no second row is inserted and no second `PaymentInitiatedEvent` is published.

```bash
curl -sS -D - -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-happy-001" \
  -d '{
    "fromAccount": "ACC-100",
    "toAccount": "ACC-200",
    "amount": 42.00,
    "currency": "USD"
  }'
```

### Simulated failure landing in the DLT

`simulateFailure: "FATAL"` skips retries and goes straight to the dead-letter topic. Use `"TRANSIENT"` to watch exponential backoff first (gateway timeout), then DLT after retries are exhausted.

```bash
curl -sS -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-fatal-001" \
  -d '{
    "fromAccount": "ACC-100",
    "toAccount": "ACC-200",
    "amount": 13.37,
    "currency": "USD",
    "simulateFailure": "FATAL"
  }'
```

Inspect the failed payment and the persisted dead letter:

```bash
curl -sS http://localhost:8080/api/v1/payments/<PAYMENT_ID>
curl -sS http://localhost:8080/api/v1/dead-letters
```

## API

| Method | Path | Notes |
| --- | --- | --- |
| `POST` | `/api/v1/payments` | Requires `Idempotency-Key`. `201` on create, `200` on replay. |
| `GET` | `/api/v1/payments/{id}` | Current status and metadata. |
| `GET` | `/api/v1/dead-letters` | Latest persisted DLT records. |
| `GET` | `/actuator/health` | Liveness of app, DB, and Kafka. |
| `GET` | `/actuator/metrics` | Micrometer metrics. |

Errors use RFC 7807 `ProblemDetail` (`application/problem+json`).

## Local development

```bash
docker compose up postgres kafka
./mvnw spring-boot:run
```

Default local credentials are for Compose only (`payments` / `payments`). Override with `SPRING_DATASOURCE_*` and `SPRING_KAFKA_BOOTSTRAP_SERVERS`.

## Tests

```bash
./mvnw test
```

Unit tests cover idempotent REST creation, duplicate-key replay, consumer deduplication, retryable vs fatal failures, and DLT persistence. Integration tests run the Spring Boot + Embedded Kafka + H2 flow end to end.

## Production trade-offs and next steps

This demo keeps the write path small enough to read in one sitting. A production payments system would typically add:

- **Transactional outbox + Debezium.** The API currently commits the payment row and then publishes to Kafka. An outbox table (or CDC) closes the dual-write gap if the process dies between those two steps.
- **Schema Registry and Avro/Protobuf.** JSON is convenient for a demo; a registry gives compatibility checks as event contracts evolve.
- **OpenTelemetry.** Trace the REST request, Kafka produce/consume, and DB transaction as one span tree, and export to a collector.
- **Stronger consumer isolation.** Separate read/write credentials, poison-pill handling for undeserializable payloads, and a replay tool for DLT records after a fix.
- **Authn/authz and request signing.** Idempotency keys should be scoped to the authenticated client, not accepted globally.

## Stack

Java 21, Spring Boot 3.5, Spring Kafka, PostgreSQL 16, Flyway, Apache Kafka KRaft, Maven Wrapper, Docker Compose.
