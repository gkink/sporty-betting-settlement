# Sports Betting Settlement Trigger Service

A Spring Boot application simulating the sports-betting event-outcome → settlement
pipeline using **Kafka** (event outcomes) and **RocketMQ** (bet settlements).

## Flow

```
  ┌──────────┐  POST /api/v1/event-outcomes
  │  Client  │──────────────────────────────────┐
  └──────────┘                                  ▼
                                     ┌──────────────────────┐
                                     │EventOutcomeController│
                                     └──────────┬───────────┘
                                                │
                                                ▼
                                     ┌──────────────────────┐
                                     │ EventOutcomeService  │──► H2: INSERT outbox_events
                                     │   (@Transactional)   │
                                     └──────────────────────┘
                                                │
                                                ▼
                                         (202 Accepted)

                              ─── async, every 500 ms ───

                                     ┌──────────────────────┐
                                     │     OutboxPoller     │──► H2: SELECT FOR UPDATE SKIP LOCKED
                                     └──────────┬───────────┘
                                                │ sync send + awaits broker ack
                                                ▼
                                     ┌──────────────────────┐
                                     │  Kafka: event-outcomes
                                     └──────────┬───────────┘
                                                ▼
                                     ┌──────────────────────┐
                                     │ EventOutcomeConsumer │
                                     └──────────┬───────────┘
                                                ▼
                                     ┌──────────────────────┐
                                     │ BetSettlementService │──► H2: claim processed_event_outcomes
                                     │  .triggerSettlement  │──► H2: SELECT open bets
                                     │   (@Transactional)   │
                                     └──────────┬───────────┘
                                                │ 1 sync RocketMQ send per matched bet
                                                ▼
                                     ┌──────────────────────┐
                                     │ RocketMQ: bet-settlements
                                     └──────────┬───────────┘
                                                ▼
                                     ┌──────────────────────┐
                                     │BetSettlementConsumer │
                                     └──────────┬───────────┘
                                                ▼
                                     ┌──────────────────────┐
                                     │ BetSettlementService │──► H2: UPDATE bet status
                                     │      .settleBet      │
                                     └──────────────────────┘
```

## Prerequisites

- JDK 25
- Maven 3.9+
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

1. `EventOutcomeService` writes an outbox row, transaction commits, **202 Accepted** returned
2. `OutboxPoller` drains the row and publishes to Kafka
3. `EventOutcomeConsumer` picks it up
4. `BetSettlementService.triggerSettlement` claims the event (dedup) and finds 3 open bets for `event-1`
5. 3 RocketMQ messages published to `bet-settlements`
6. `BetSettlementConsumer` settles each bet (bet-1 → WON, bet-2 → LOST, bet-3 → WON)

POSTing the same payload again still returns 202, but the trigger logs
*"Skipping already-processed event outcome eventId=event-1"* — DB-level idempotency
at work.

Check the H2 console to confirm bet rows now have `status` and `settled_at` set.

## Test

```bash
mvn test
```

Unit tests cover the matching logic, the won/lost assignment, the dedup
short-circuit, idempotency on replay, and the missing-bet case.

## Project structure

```
src/main/java/com/sporty/betting/
├── BettingSettlementApplication.java         @EnableScheduling for OutboxPoller
├── api/
│   ├── EventOutcomeController.java           REST entry point
│   └── dto/EventOutcomeRequest.java
├── domain/
│   ├── Bet.java                              JPA entity
│   ├── BetStatus.java                        OPEN / WON / LOST
│   ├── OutboxEvent.java                      outbox row (API → Kafka relay)
│   └── ProcessedEventOutcome.java            DB-level dedup marker
├── repository/
│   ├── BetRepository.java
│   ├── OutboxEventRepository.java            FOR UPDATE SKIP LOCKED batch query
│   └── ProcessedEventOutcomeRepository.java
├── service/
│   ├── EventOutcomeService.java              writes outbox row in a tx → 202
│   └── BetSettlementService.java             claim + fan-out + settle
├── messaging/
│   ├── EventOutcomeMessage.java              Kafka payload
│   ├── BetSettlementMessage.java             RocketMQ payload
│   ├── Topics.java                           topic-name constants
│   ├── outbox/
│   │   ├── OutboxPoller.java                 @Scheduled drain, every 500 ms
│   │   ├── OutboxKafkaPublisher.java         sync send + bounded ack timeout
│   │   └── OutboxPublishException.java
│   ├── kafka/
│   │   └── EventOutcomeConsumer.java
│   └── rocketmq/
│       ├── BetSettlementProducer.java        syncSend + SendStatus check
│       └── BetSettlementConsumer.java
└── config/
    └── DataSeeder.java                       seeds H2 on startup
```

## Design decisions

### Reliability model

- **At-least-once at every broker boundary; idempotency in the DB.** Duplicates
  can arrive from the HTTP layer (client retries), the outbox poller (retry after
  partial failure), or Kafka redelivery. The system absorbs them with two DB-level
  guards:
  - `processed_event_outcomes(event_id PK)` — the trigger short-circuits on
    `existsById`; the PK is the race-safe backstop if two consumers race past
    the pre-check.
  - `Bet.status == OPEN` — `settleBet` no-ops on already-settled bets, so
    duplicate RocketMQ messages are harmless.

- **Transactional outbox between the API and Kafka.** The controller writes a
  row to `outbox_events` in the same DB transaction that returns the 202. A
  scheduled `OutboxPoller` (every 500 ms, `FOR UPDATE SKIP LOCKED`) publishes
  to Kafka and marks the row published. Kafka downtime doesn't propagate to
  the API; the 202 stays honest.

- **No outbox on the Kafka → RocketMQ hop, deliberately.** The trigger does
  synchronous RocketMQ sends inside the Kafka consumer thread. If anything
  fails, the Kafka offset isn't committed, the outcome is redelivered, and the
  `status == OPEN` guard absorbs any duplicates from the previous attempt.
  This works up to the point where `max.poll.interval.ms` (~5 min) limits how
  many bets you can fan out per outcome — at that volume an outbox on this
  hop becomes necessary.

- **Synchronous publishes everywhere with explicit acks.**
  - Kafka: `acks: all`; the outbox poller awaits the `SendResult` with a
    bounded timeout before marking the row published.
  - RocketMQ: `syncSend(...)` + `result.getSendStatus() == SEND_OK` check,
    so degraded broker states (`FLUSH_DISK_TIMEOUT`, `SLAVE_NOT_AVAILABLE`)
    surface as exceptions and the surrounding tx rolls back instead of
    silently losing the message.

### Modeling

- **Layered packages by responsibility** (`api`, `service`, `domain`,
  `repository`, `messaging`). Messaging is split per broker so Kafka- and
  RocketMQ-specific concerns never bleed into business code.
- **Separate DTOs for API and messaging.** `EventOutcomeRequest` (HTTP) and
  `EventOutcomeMessage` (Kafka payload) are distinct types so the two
  contracts can evolve independently.
- **Keying Kafka messages by `eventId`** preserves per-event ordering across
  partitions.
- **Single source of truth for topic names** in `Topics.java`, referenced from
  consumer annotations as compile-time constants — producer and consumer
  can't drift apart.
- **Returns `202 Accepted`** from the POST endpoint, and the durability of
  that acceptance lives in the outbox row — Kafka can be down and the API
  still returns honestly.

### Known limitations (called out, not fixed)

- **Per-event, not per-market, settlement.** `findByEventIdAndStatus(eventId,
  OPEN)` settles every open bet on the event regardless of market. A bet on
  "total goals > 2.5" gets compared against the match-winner ID and almost
  certainly marked LOST. Real fix: scope outcomes by `(eventId, marketId)`.
- **`Bet.eventWinnerId` is semantically the user's pick**, not the event's
  winner. The settlement comparison
  `Objects.equals(bet.getEventWinnerId(), outcome.eventWinnerId())` works
  only because of this conflation. Should be renamed `selectedWinnerId`.
- **No `@Version` on `Bet`.** Two concurrent `settleBet` calls on the same
  betId can both pass the `status == OPEN` check and both UPDATE. End state
  is consistent (both write `WON`), but if a side effect like a payout call
  were added inside `applySettlement` it would fire twice.

## What I'd add next

- `@Version` on `Bet` for optimistic locking on the settle step.
- Payout outbox: a `payout_intents` table written in the same tx as the bet
  status update, drained by a poller that calls the money API with `betId`
  as the idempotency key.
- DLQ wiring: `DefaultErrorHandler` + `DeadLetterPublishingRecoverer` on
  Kafka, an explicit retry topic for RocketMQ.
- Per-market scope on outcomes and bet selection (fixes the limitation above).
- Real persistence (Postgres) with Flyway migrations.
- OpenAPI / springdoc for the REST contract.
- Integration test using `EmbeddedKafka` + a RocketMQ test container.
- Metrics (Micrometer): outbox lag, settlement count, per-bet latency.
