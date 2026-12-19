# 08 — Tough bank: Kafka and microservices design (optional)

## Kafka

### Q1. (T) Can Kafka give exactly-once processing? Explain how and its limits.

**Key points:** idempotent producer (default since 3.0); transactions + `read_committed` for read-process-write inside Kafka; external DB writes need an idempotent consumer or outbox.

<details><summary>Detailed answer</summary>

**Three building blocks:**

1. **Idempotent producer** (`enable.idempotence=true`, default since Kafka 3.0): the broker uses a producer ID and sequence numbers per partition to drop duplicates caused by retries. Gives exactly-once **writes** per partition for one producer session.
2. **Transactions** (`transactional.id` set): a producer writes to several partitions **and** commits consumer offsets atomically (`sendOffsetsToTransaction`). Either all are visible or none.
3. **Consumers with `isolation.level=read_committed`** skip messages from aborted transactions.

Together this gives exactly-once for **consume → transform → produce** when input and output are both Kafka (Kafka Streams: `processing.guarantee=exactly_once_v2`; Spring Kafka: `KafkaTransactionManager`).

**Limits a strong candidate names:**

- It doesn't cover **side effects outside Kafka**: a DB write, an email, a REST call. If the consumer writes to PostgreSQL and then crashes before committing the offset, the message is reprocessed. You need:
  - an **idempotent consumer**: store a processed message ID (or use a natural key with upsert / unique constraint), or
  - write the DB change and the offset in the **same DB transaction**, or
  - the **outbox pattern** for the producing side.
- Transactions add latency and need careful `transactional.id` management.

The honest summary: "Kafka gives exactly-once inside Kafka; end-to-end it's at-least-once delivery plus idempotent processing."

</details>

### Q2. (T) How do you guarantee ordering, and what can break it?

**Key points:** order only within a partition; key by entity (orderId). Breaks: adding partitions, retries without idempotence, parallel processing in consumer.

<details><summary>Detailed answer</summary>

**Guarantee:** Kafka keeps order **within one partition**. The producer's default partitioner sends all messages with the same **key** to the same partition (hash of key mod number of partitions). So key by the entity whose events must stay in order: `orderId`, `accountId`.

**What breaks ordering:**

- **Adding partitions:** the hash mapping changes, so new events for `order-42` may go to a different partition than old ones, and a consumer may process them out of order. Plan partition count up front or migrate to a new topic.
- **Retries without idempotence:** with `max.in.flight.requests.per.connection > 1` and no idempotence, batch 1 fails and is retried after batch 2 succeeded → reordered. With **idempotence on**, order is kept for up to 5 in-flight requests.
- **Consumer-side parallelism:** a listener that hands records to a thread pool, or Spring Kafka `concurrency` combined with custom async processing, loses order. Process a partition sequentially, or use a key-based parallel consumer (for example Confluent Parallel Consumer with key ordering).
- **Retry topics / DLT:** sending a failed message to a retry topic while later messages for the same key continue = reordering. If strict order matters, block and retry in place (or park all later messages for that key).
- **Null keys:** sticky partitioning spreads them, no order across partitions.

Global ordering across a whole topic needs one partition, which kills throughput; rarely the right answer.

</details>

### Q3. (T) Consumer lag keeps growing on one topic. Walk me through it.

**Key points:** per-partition lag (hot partition or all?); slow processing; rebalances from `max.poll.interval.ms`; consumers > partitions are idle; batch, scale, tune.

<details><summary>Detailed answer</summary>

**1. Measure per partition:** `kafka-consumer-groups.sh --describe --group orders-svc` (or Azure Monitor / Event Hubs metrics, Burrow, Prometheus exporter). Look at lag per partition and which consumer owns it.

**2. Read the pattern:**

| Pattern | Likely cause | Fix |
|---|---|---|
| Lag on **one** partition | Hot key (one customer sends most events) or one slow consumer instance | Better key design, split hot keys, check that instance |
| Lag on **all** partitions, steady growth | Processing slower than incoming rate | Faster processing (batch DB writes, async I/O), more consumers up to partition count, more partitions |
| Lag in waves, logs show **rebalancing** | Poll loop takes longer than `max.poll.interval.ms` (default 5 min), consumer kicked out, rebalance, repeat | Lower `max.poll.records`, speed up per-record work, raise the interval; use cooperative-sticky assignor and static membership (`group.instance.id`) to reduce rebalance cost |
| Consumers > partitions | Extra consumers sit idle | Scale partitions, not just pods |
| Lag after deploy | New code slower, or crashing and restarting | Check errors, CPU, GC |

**3. Check downstream:** the DB or API the consumer writes to is often the real bottleneck.

**4. Autoscaling:** KEDA Kafka scaler (on AKS or Container Apps) scales consumer pods on lag, capped at partition count.

</details>

### Q4. (T) One bad message keeps failing and blocks the partition. What's your design?

**Key points:** bounded retries with backoff, then dead-letter topic; Spring Kafka `DefaultErrorHandler` + `DeadLetterPublishingRecoverer` or `@RetryableTopic`; alert and replay.

<details><summary>Detailed answer</summary>

A "poison pill" (bad JSON, missing reference data, a bug for one case) retried forever stops the whole partition. Design:

**1. Classify errors**

- **Non-retryable** (deserialisation error, validation error): send straight to the DLT.
- **Retryable** (DB timeout, downstream 503): retry with backoff.

**2. Blocking retries + DLT (keeps order):**

```java
@Bean
DefaultErrorHandler errorHandler(KafkaTemplate<Object, Object> template) {
    var recoverer = new DeadLetterPublishingRecoverer(template);   // -> orders.DLT
    var handler = new DefaultErrorHandler(recoverer, new ExponentialBackOff(1000, 2.0));
    handler.addNotRetryableExceptions(ValidationException.class);
    return handler;
}
```

Use `ErrorHandlingDeserializer` so a deserialisation failure becomes a DLT record instead of an endless loop.

**3. Non-blocking retries (better throughput, loses order for that key):**

```java
@RetryableTopic(attempts = "4", backoff = @Backoff(delay = 2000, multiplier = 2))
@KafkaListener(topics = "orders")
void onOrder(Order o) { ... }
```

Creates `orders-retry-0`, `-retry-1`… and `orders-dlt`, so the main partition keeps moving.

**4. Operate it:** DLT messages carry headers with the exception and original offset; alert on DLT count; a replay tool or pipeline to re-publish after fixing; retention on the DLT long enough to investigate.

</details>

### Q5. (T) What producer and topic settings stop data loss when a broker dies?

**Key points:** RF=3, `min.insync.replicas=2`, `acks=all`, unclean leader election off; trade-off: unavailable if two replicas down.

<details><summary>Detailed answer</summary>

| Setting | Value | Why |
|---|---|---|
| `replication.factor` (topic) | 3 | Data on three brokers (ideally across availability zones/racks) |
| `min.insync.replicas` (topic/broker) | 2 | A write needs at least 2 in-sync copies |
| `acks` (producer) | `all` (default since 3.0) | Leader waits for all in-sync replicas before acknowledging |
| `enable.idempotence` (producer) | true | No duplicates from retries |
| `unclean.leader.election.enable` | false (default) | An out-of-sync replica can't become leader and silently drop data |
| `retries` / `delivery.timeout.ms` | high / e.g. 120 s | Producer keeps retrying through leader failover |

**How it behaves:** one broker down → still 2 in-sync replicas → writes continue with no loss. Two brokers down → only 1 in-sync replica → producer gets `NotEnoughReplicasException`: the topic becomes **unavailable for writes** instead of losing data. That's the deliberate trade-off.

Also mention: `acks=1` loses data if the leader dies before followers copy; `acks=0` is fire-and-forget. Consumers should commit offsets **after** processing, not with auto-commit before processing is done.

On Azure Event Hubs, replication and durability are managed by the service; the producer-side settings (acks, idempotence, retries) still matter.

</details>

### Q6. (T) Moving from self-hosted Kafka to Azure Event Hubs with the Kafka endpoint: what do you check?

**Key points:** feature support per tier (compaction, transactions); partition/throughput limits; no broker config; auth via SAS or Entra ID; port 9093 config.

<details><summary>Detailed answer</summary>

Event Hubs exposes a **Kafka-protocol endpoint**, so most Kafka clients work by changing configuration, but it is **not** a Kafka cluster:

**Connection changes**

```properties
bootstrap.servers=mynamespace.servicebus.windows.net:9093
security.protocol=SASL_SSL
sasl.mechanism=OAUTHBEARER        # Entra ID (preferred) — or PLAIN with a SAS connection string
```

**Checklist:**

- **Tier and features:** Basic has no Kafka endpoint. Check that the tier supports what you use: log compaction, Kafka transactions/exactly-once, retention period, Schema Registry. Support differs between Standard, Premium and Dedicated, and changes over time, so check the current Microsoft docs.
- **Concepts map:** topic = event hub, consumer group = consumer group, namespace = cluster.
- **Limits:** partitions per event hub, consumer groups, throughput units / processing units, max message size (1 MB). Size the namespace from current peak MB/s.
- **No broker access:** you can't set broker configs, run Kafka admin scripts that need broker internals, use Kafka Connect inside it (run Connect yourself), or use ZooKeeper/KRaft tooling.
- **Auth:** move from SASL/SCRAM or mTLS to Entra ID (OAuth) with managed identity, or SAS keys.
- **Networking:** private endpoints, and clients must reach port 9093.
- **Migration:** MirrorMaker 2 to replicate topics, switch producers and consumers in waves, verify lag and offsets, roll back plan.
- **Ecosystem:** Kafka Streams and ksqlDB have limitations; test them early.

</details>

## Microservices design

```mermaid
flowchart LR
    S["Order service"] -->|one DB transaction| DB[("orders +<br/>outbox table")]
    DB --> R["Relay<br/>poller / Debezium"]
    R --> K["Kafka topic"]
    K --> C["Consumers<br/>idempotent"]
```

### Q7. (T) A service saves an order and must publish an event. How do you avoid the order being saved without the event, or the reverse?

**Key points:** outbox pattern: order + outbox row in one DB transaction; relay (poller or Debezium CDC) publishes; consumers idempotent.

<details><summary>Detailed answer</summary>

**The problem (dual write):** saving to the DB and sending to Kafka are two systems with no shared transaction.

- Save, then send → crash in between → order exists, no event.
- Send, then save → save fails → event for an order that doesn't exist.

**Outbox pattern:**

1. In **one local DB transaction**, insert the order **and** a row in an `outbox` table (`id`, `aggregate_id`, `type`, `payload`, `created_at`).
2. A separate **relay** reads new outbox rows and publishes them to Kafka:
   - **Polling publisher:** a scheduled job selects unsent rows, publishes, marks them sent.
   - **CDC (Change Data Capture):** Debezium reads the DB's transaction log and publishes outbox rows (Debezium has an outbox event router).
3. Rows are deleted or archived after publishing.

**Guarantee:** at-least-once publishing (the relay may publish twice if it crashes after send and before marking), so **consumers must be idempotent** (dedupe on event ID).

Also good: event ordering per aggregate by using `aggregate_id` as the Kafka key; the alternative "listen to yourself" pattern; why 2PC/XA isn't used (not supported by Kafka, slow, fragile).

</details>

### Q8. (T) Payment succeeded but inventory reservation failed in another service. How do you keep data consistent without a distributed transaction?

**Key points:** saga, choreography or orchestration; compensating actions (refund); idempotent steps; timeouts.

<details><summary>Detailed answer</summary>

**Saga** = a sequence of local transactions, each in its own service, with a **compensating action** for each step that undoes its business effect.

Order flow: create order (PENDING) → charge payment → reserve inventory → confirm order. If inventory fails: **compensate** → refund payment → cancel order.

**Two styles:**

| | Choreography | Orchestration |
|---|---|---|
| How | Each service reacts to events (`PaymentCompleted` → inventory reserves) | A central orchestrator tells each service what to do and tracks state |
| Pros | Simple for 2–3 steps, loose coupling | Flow is visible in one place, easier to change and monitor |
| Cons | Hard to follow as steps grow; cyclic dependencies | Orchestrator is extra component |
| Tools | Kafka events | Temporal, Camunda, Azure Durable Functions, a state machine in a service |

**What makes it work:**

- **Idempotent** steps and compensations (they may be retried).
- **Semantic locks / states:** order stays PENDING until the saga completes, so the UI doesn't show it as confirmed.
- **Timeouts:** if inventory never answers, the saga compensates.
- Compensations are business actions (refund, cancel), not database rollbacks; some actions can't be undone (email sent), so order the steps so the non-reversible ones come last.
- Outbox for publishing each step's events reliably.

</details>

### Q9. (T) One downstream service is slow and takes your whole service down. How do you protect it?

**Key points:** timeouts everywhere; circuit breaker and bulkhead (Resilience4j); retries only with backoff and for idempotent calls; fallback; alerts.

<details><summary>Detailed answer</summary>

**Why it cascades:** calls to the slow service wait, holding request threads (and maybe DB connections). The thread pool fills up, so even endpoints that don't use that service stop responding.

**Defences (Resilience4j with Spring Boot):**

- **Timeouts** on every outbound call: connect and read timeouts on `RestClient`/`WebClient`, `TimeLimiter` for async. No call should be able to wait forever.
- **Circuit breaker:** after, say, 50% failures or slow calls in a sliding window, the breaker **opens** and calls fail fast for a period; then **half-open** lets a few test calls through.

```yaml
resilience4j.circuitbreaker.instances.inventory:
  sliding-window-size: 20
  failure-rate-threshold: 50
  slow-call-duration-threshold: 2s
  slow-call-rate-threshold: 50
  wait-duration-in-open-state: 30s
```

- **Bulkhead:** limit concurrent calls to that service (semaphore or separate thread pool) so it can use at most, for example, 20 threads, and the rest of the app keeps working.
- **Retry** only for idempotent operations, with exponential backoff and jitter, and fewer attempts than the timeout budget allows. Retries without backoff make the outage worse (retry storm).
- **Fallback:** cached data, a default response, or a clear "try later" error.
- **Rate limiting** on your own API to shed load.
- **Observability:** breaker state metrics and alerts; distributed tracing to see which dependency is slow.

At platform level, a service mesh (Istio, Linkerd) can add timeouts, retries and outlier detection too, but the app should still be safe on its own.

</details>
