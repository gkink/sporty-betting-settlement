# Sports Betting Settlement Trigger Service

A Spring Boot application simulating the sports-betting event-outcome → settlement
pipeline using **Kafka** (event outcomes) and **RocketMQ** (bet settlements).

## Flow

```
  ┌──────────┐  POST /api/v1/event-outcomes
  │  Client  │──────────────────────────────────┐
  └──────────┘                                  ▼
                                       ┌─────────────────────┐
                                       │ EventOutcomeController│
                                       └──────────┬──────────┘
                                                  │
                                                  ▼
                                       ┌─────────────────────┐
                                       │   Kafka producer    │
                                       └──────────┬──────────┘
                                                  │ topic: event-outcomes
                                                  ▼
                                       ┌─────────────────────┐
                                       │   Kafka consumer    │
                                       └──────────┬──────────┘
                                                  │
                                                  ▼
                                       ┌─────────────────────┐
                                       │BetSettlementService │──► H2: SELECT open bets
                                       │  .triggerSettlement │
                                       └──────────┬──────────┘
                                                  │ 1 message per matched bet
                                                  ▼
                                       ┌─────────────────────┐
                                       │  RocketMQ producer  │
                                       └──────────┬──────────┘
                                                  │ topic: bet-settlements
                                                  ▼
                                       ┌─────────────────────┐
                                       │  RocketMQ consumer  │
                                       └──────────┬──────────┘
                                                  │
                                                  ▼
                                       ┌─────────────────────┐
                                       │BetSettlementService │──► H2: UPDATE bet status
                                       │     .settleBet      │
                                       └─────────────────────┘
```

## Prerequisites

- JDK 17+
- Maven 3.9+ (or use the bundled `./mvnw` if you add the wrapper)
- Docker + Docker Compose

## Run

```bash
# 1. Start Kafka and RocketMQ
docker compose up -d

# 2. Wait ~20–30s for the RocketMQ broker to register with the namesrv
docker compose logs -f rocketmq-broker   # Ctrl-C once you see "boot success"

# 3. Run the app
mvn spring-boot:run
```

The app boots on **http://localhost:8080** and seeds five sample bets into H2:

| betId | userId   | eventId | marketId | winnerId | amount |
|-------|----------|---------|----------|----------|--------|
| bet-1 | user-100 | event-1 | market-1 | winner-A | 25.00  |
| bet-2 | user-101 | event-1 | market-1 | winner-B | 50.00  |
| bet-3 | user-102 | event-1 | market-2 | winner-A | 10.00  |
| bet-4 | user-103 | event-2 | market-1 | winner-X | 75.00  |
| bet-5 | user-104 | event-2 | market-1 | winner-Y | 120.00 |

The H2 console is available at <http://localhost:8080/h2-console>
(JDBC URL: `jdbc:h2:mem:bettingdb`, user `sa`, no password).

## Try it

Publish an outcome where **winner-A** wins **event-1**:

```bash
curl -X POST http://localhost:8080/api/v1/event-outcomes \
  -H "Content-Type: application/json" \
  -d '{
    "eventId": "event-1",
    "eventName": "Champions League Final",
    "eventWinnerId": "winner-A"
  }'
```

You should see log lines flow through:

1. Kafka publish on `event-outcomes`
2. Kafka consumer picks it up
3. 3 open bets matched for `event-1`
4. 3 RocketMQ messages published to `bet-settlements`
5. RocketMQ consumer settles each bet (bet-1 → WON, bet-2 → LOST, bet-3 → WON)

Check the H2 console afterwards to confirm bet rows now have `status` and `settled_at` set.

## Test

```bash
mvn test
```

Unit tests cover the matching logic, the won/lost assignment, idempotency on replay,
and the missing-bet case.

## Project structure

```
src/main/java/com/sporty/betting/
├── BettingSettlementApplication.java
├── api/
│   ├── EventOutcomeController.java         REST entry point
│   └── dto/EventOutcomeRequest.java
├── domain/
│   ├── Bet.java                            JPA entity
│   └── BetStatus.java                      OPEN / WON / LOST
├── repository/
│   └── BetRepository.java                  Spring Data JPA
├── service/
│   ├── EventOutcomeService.java            publishes to Kafka
│   └── BetSettlementService.java           matching + settlement (idempotent)
├── messaging/
│   ├── EventOutcomeMessage.java            Kafka payload
│   ├── BetSettlementMessage.java           RocketMQ payload
│   ├── Topics.java                         topic-name constants
│   ├── kafka/
│   │   ├── EventOutcomeProducer.java
│   │   └── EventOutcomeConsumer.java
│   └── rocketmq/
│       ├── BetSettlementProducer.java
│       └── BetSettlementConsumer.java
└── config/
    └── DataSeeder.java                     seeds H2 on startup
```

## Design decisions

- **Layered packages by responsibility** (`api`, `service`, `domain`, `repository`,
  `messaging`). Messaging is split per broker so Kafka-specific and RocketMQ-specific
  concerns never bleed into business code.
- **Separate DTOs for API and messaging.** `EventOutcomeRequest` (HTTP) and
  `EventOutcomeMessage` (Kafka payload) are distinct types so the two contracts can
  evolve independently.
- **Settlement is idempotent.** `BetSettlementService.settleBet` checks
  `status == OPEN` before updating, so RocketMQ at-least-once delivery and Kafka
  redelivery cannot double-settle a bet.
- **Keying Kafka messages by `eventId`** preserves per-event ordering across
  partitions — important if multiple outcomes are ever published for the same event.
- **Two messaging hops are intentional.** Kafka carries the *event outcome* (one
  message per event); RocketMQ carries the *fan-out* of per-bet settlement messages.
  This mirrors the typical real-world split where the fan-out queue can scale
  independently of the upstream event stream.
- **Single source of truth for topic names** in `Topics.java` so producer and
  consumer can never drift apart.
- **`BetStatus` lifecycle** (`OPEN` → `WON` / `LOST`) gives a basis for idempotency
  *and* a foundation for future states like `VOID`, `CASHED_OUT`, or `PAYOUT_PENDING`.
- **`@Transactional(readOnly = true)`** on `triggerSettlement` and a write
  transaction on `settleBet` to keep DB access cleanly bounded.
- **Returns `202 Accepted`** from the POST endpoint — the settlement work is
  asynchronous, so a `200 OK` would be misleading.

## What I'd add next (out of scope for 90 minutes)

- Dead-letter handling: `DefaultErrorHandler` + `DeadLetterPublishingRecoverer` on
  Kafka, and an explicit retry topic for RocketMQ.
- Optimistic locking (`@Version`) on `Bet` to harden idempotency against concurrent
  consumers.
- Outbox pattern (or Kafka transactions) between the DB write and the RocketMQ
  publish, so a crash between the two steps can't lose settlements.
- A real persistence layer (Postgres) with Flyway migrations.
- OpenAPI / springdoc for the REST contract.
- Integration test using `EmbeddedKafka` + a RocketMQ test container.
- Metrics (Micrometer) on consumer lag, settlement count, and per-bet latency.
