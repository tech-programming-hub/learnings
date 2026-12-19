# 07 — Tough bank: Java and Spring Boot (optional)

### Q1. (T) How does Spring Boot auto-configuration work, and how do you find out why a bean was or wasn't created?

**Key points:** `@SpringBootApplication` enables it; Boot 3 reads `AutoConfiguration.imports`; each class guarded by `@Conditional...`; debug with `--debug` or `/actuator/conditions`.

<details><summary>Detailed answer</summary>

**Mechanism**

- `@SpringBootApplication` = `@SpringBootConfiguration` + `@ComponentScan` + `@EnableAutoConfiguration`.
- `@EnableAutoConfiguration` loads the class names listed in `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` in every jar on the classpath (Boot 3; Boot 2 used `spring.factories`).
- Each auto-configuration class is a `@AutoConfiguration` guarded by conditions:
  - `@ConditionalOnClass(DataSource.class)`: only if the library is on the classpath.
  - `@ConditionalOnMissingBean`: only if **you** haven't defined your own bean. This is why defining your own bean "turns off" the default.
  - `@ConditionalOnProperty(prefix="spring.kafka", name="enabled")`: driven by properties.
- Auto-configurations are processed **after** user configuration, and ordered with `@AutoConfiguration(before=..., after=...)`.

**Debugging**

- Start with `--debug` (or `debug=true`): prints the **Conditions Evaluation Report**: positive matches, negative matches with the reason ("did not find class X", "found bean Y").
- `/actuator/conditions` shows the same at runtime; `/actuator/beans` lists all beans; `/actuator/configprops` shows bound properties.
- Exclude one: `@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)` or `spring.autoconfigure.exclude`.

A strong candidate may also have written their own starter (an auto-config module plus a starter POM) for shared concerns like logging or telemetry.

</details>

### Q2. (T) Give three cases where `@Transactional` silently does not work.

**Key points:** self-invocation bypasses proxy; non-public method or final class; checked exceptions don't roll back; exception swallowed.

<details><summary>Detailed answer</summary>

`@Transactional` works through a **proxy** around the bean. Anything that bypasses the proxy or hides the exception breaks it:

1. **Self-invocation:** `this.saveOrder()` from another method in the same class calls the real object, not the proxy, so no transaction starts. Fix: move the method to another bean, or inject the bean into itself / use `TransactionTemplate`.
2. **Method visibility / final:** on CGLIB proxies, `final` methods can't be overridden, and (before Spring 6) only `public` methods were transactional. Private methods never are.
3. **Checked exceptions:** by default Spring rolls back only on `RuntimeException` and `Error`. A checked `IOException` commits. Fix: `@Transactional(rollbackFor = Exception.class)`.
4. **Exception swallowed:** `try { ... } catch (Exception e) { log.error(...) }` inside the method means the proxy never sees the exception, so it commits.
5. **Wrong thread:** work started in `@Async` methods or `CompletableFuture` runs in another thread, outside the transaction (transactions are thread-bound).
6. **`readOnly` and propagation misunderstandings:** calling a `REQUIRES_NEW` method from the same class (self-invocation again) doesn't create a new transaction; an inner `REQUIRED` method that throws marks the outer transaction rollback-only, causing `UnexpectedRollbackException` if the outer catches it.

Bonus: the bean must be Spring-managed (not created with `new`).

</details>

### Q3. (T) A JPA endpoint makes 201 SQL queries for 200 orders. What is happening and how do you fix it?

**Key points:** N+1 from lazy associations; fetch join, `@EntityGraph`, batch fetching, DTO projection; turn off open-in-view.

<details><summary>Detailed answer</summary>

**Cause:** 1 query loads 200 orders; then for each order the code touches a **lazy** association (`order.getCustomer().getName()`), so Hibernate runs 1 more query per order = **N+1**.

**Fixes:**

- **Fetch join** for this use case:

```java
@Query("select o from Order o join fetch o.customer where o.status = :status")
List<Order> findWithCustomer(@Param("status") Status status);
```

- **Entity graph**, declarative:

```java
@EntityGraph(attributePaths = {"customer", "items"})
List<Order> findByStatus(Status status);
```

- **Batch fetching:** `spring.jpa.properties.hibernate.default_batch_fetch_size=50` → loads lazy associations 50 at a time (`where id in (...)`), turning 200 queries into 4.
- **DTO projection** when you only need a few fields: `select new com.acme.OrderView(o.id, c.name) from Order o join o.customer c`.

**Cautions:**

- Join-fetching **two collections** (bags) causes `MultipleBagFetchException` or a cartesian product; use `Set`, separate queries, or batch fetching.
- Join fetch with pagination makes Hibernate paginate in memory (warning HHH90003004); page IDs first, then fetch.
- **`spring.jpa.open-in-view=false`**: Boot's default (true) keeps the session open during view rendering, hiding N+1 in JSON serialisation.

**Detect it:** Hibernate statistics, a SQL logger (datasource-proxy), or Application Insights showing hundreds of identical dependency calls; add a test that asserts query count.

</details>

### Q4. (T) Under load, requests hang and logs show `Connection is not available, request timed out`. What do you do?

**Key points:** HikariCP pool exhausted: long transactions, leaks, slow queries, pool vs thread count; fix cause first; DB has connection limits.

<details><summary>Detailed answer</summary>

**What it means:** every connection in the HikariCP pool is in use, and a thread waited longer than `connectionTimeout` (default 30 s) for one.

**Investigate:**

- **Metrics:** HikariCP metrics via Micrometer (`hikaricp_connections_active`, `_pending`, `_usage`) in Actuator/Prometheus/Application Insights. Active = max and pending > 0 confirms exhaustion.
- **Leaks:** set `spring.datasource.hikari.leak-detection-threshold=20000` (ms); Hikari logs a stack trace of code holding a connection longer than that.
- **Slow queries:** DB-side (Query Store on Azure SQL, `pg_stat_statements` on PostgreSQL); a missing index makes each connection busy longer.
- **Long transactions:** `@Transactional` around remote HTTP calls or file processing holds a DB connection the whole time. Move remote calls outside the transaction.
- **Thread dump** (`jcmd <pid> Thread.print`) shows many threads waiting in `HikariPool.getConnection`.

**Fix in order:**

1. Fix leaks, slow queries and long transactions.
2. Then size the pool. More is not better: the DB has a max connection limit **shared by all pods** (for example, 20 pods × 20 = 400 connections). A pool of 10–20 per instance is typical; use PgBouncer (built into Azure PostgreSQL Flexible Server) if many instances.
3. Make sure server threads (Tomcat `server.tomcat.threads.max`, default 200) aren't far above the pool size, or add a bulkhead so requests fail fast instead of piling up.

</details>

### Q5. (T) Boot 3 with Java 21 virtual threads: what do you gain and what can bite you?

**Key points:** `spring.threads.virtual.enabled=true`; blocking I/O scales cheaply. Risks: pinning in `synchronized` (Java 21–23), ThreadLocal-heavy code, DB pool becomes the limit.

<details><summary>Detailed answer</summary>

**Gain:** with `spring.threads.virtual.enabled=true` (Boot 3.2+), Tomcat request handling, `@Async`, scheduled tasks and some messaging listeners run on **virtual threads**. A virtual thread that blocks on I/O (JDBC, HTTP call) unmounts from its carrier OS thread, so thousands of concurrent blocking requests are cheap. You keep simple blocking code instead of reactive WebFlux.

**What can bite you:**

- **Pinning:** on Java 21 to 23, blocking inside a `synchronized` block or method keeps the virtual thread pinned to its carrier thread. With few carrier threads (one per CPU core), a few pinned threads can stall the whole app. Some older JDBC drivers and libraries use `synchronized` heavily. Detect with `-Djdk.tracePinnedThreads=full` (older JDKs) or JFR event `jdk.VirtualThreadPinned`; fix with `ReentrantLock`. Java 24 (JEP 491) removed most of this pinning.
- **Downstream limits:** the bottleneck moves to the DB pool and downstream services. 10,000 virtual threads sharing a pool of 20 connections still wait; you need limits (semaphores, bulkheads).
- **ThreadLocal:** millions of virtual threads each with large ThreadLocal caches use a lot of memory; thread pools that cached things per thread no longer reuse threads.
- **CPU-bound work** gains nothing.
- **Observability:** thread dumps look different (`jcmd <pid> Thread.dump_to_file -format=json`).

A strong candidate says they would load-test before and after, not just turn the flag on.

</details>

### Q6. (T) Pods of a Spring Boot app restart in a loop on AKS right after deploy, but the app works locally.

**Key points:** liveness probe before startup ends (use startupProbe); liveness checking DB; memory limit vs heap (OOMKilled); separate liveness/readiness; graceful shutdown.

<details><summary>Detailed answer</summary>

**Investigate:**

```bash
kubectl get pods                                # RESTARTS count, CrashLoopBackOff
kubectl describe pod <pod>                      # Last State: Terminated, Reason: OOMKilled / Error; probe failures in Events
kubectl logs <pod> --previous                   # logs from the crashed container
```

**Common causes:**

1. **Liveness probe kills a slow-starting app.** Spring Boot may take 40–90 s to start in a small container; the liveness probe fails at 30 s, Kubernetes restarts it, forever. Fix: a **startupProbe** that allows enough time (for example `failureThreshold: 30`, `periodSeconds: 5`), so liveness only starts after startup succeeds.
2. **Liveness includes the database.** If `/actuator/health` checks the DB and the DB has a blip, every pod is restarted at once. Use the dedicated probe groups:

```yaml
management:
  endpoint:
    health:
      probes:
        enabled: true          # /actuator/health/liveness and /readiness
      group:
        readiness:
          include: readinessState,db
```

   Liveness = "is the JVM stuck?" only; readiness = "can I take traffic?" (DB, downstream).
3. **OOMKilled:** the container memory limit is lower than heap + metaspace + thread stacks + direct memory. Use `-XX:MaxRAMPercentage=75` instead of a fixed `-Xmx` and set requests = limits for memory.
4. **Config differences:** missing env variables, secrets or Key Vault access in the cluster; app exits at startup (check `--previous` logs).
5. **Shutdown:** add `server.shutdown=graceful` and a `preStop` sleep so in-flight requests finish during rollouts.

</details>

### Q7. (T) Production JVM's memory keeps growing until OOMKilled. How do you investigate?

**Key points:** heap vs native; heap dump + Eclipse MAT; GC logs; Native Memory Tracking; container limit vs `MaxRAMPercentage`.

<details><summary>Detailed answer</summary>

**1. Which memory?**

- `java.lang.OutOfMemoryError: Java heap space` in logs → **heap** problem.
- Container **OOMKilled** with no Java OOM error → total process memory (heap + **non-heap**) exceeded the container limit.

**2. Heap investigation**

- Metrics: heap used after GC over time (Micrometer `jvm_memory_used_bytes{area="heap"}`, Application Insights). A sawtooth whose **floor keeps rising** = leak.
- Heap dump: `jcmd <pid> GC.heap_dump /tmp/heap.hprof`, or automatically with `-XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/dumps` (mount a volume so it survives the restart).
- Analyse in **Eclipse MAT**: Leak Suspects report, dominator tree. Typical leaks: unbounded caches (static `Map`), listeners never removed, ThreadLocals in thread pools, large Hibernate sessions, too many classloaders.

**3. Non-heap investigation**

- Enable **Native Memory Tracking**: `-XX:NativeMemoryTracking=summary`, then `jcmd <pid> VM.native_memory summary` to see metaspace, thread stacks, code cache, direct buffers.
- Common causes: many threads (each ~1 MB stack), Netty/NIO direct buffers, metaspace growth from dynamic class generation, native libraries.

**4. Container sizing**

- `-XX:MaxRAMPercentage=75` leaves room for non-heap. A fixed `-Xmx` equal to the container limit guarantees OOMKilled.
- GC logs (`-Xlog:gc*`) to see GC frequency and pause times; choose G1 (default) or ZGC for low pause.

**5. Fix and prevent:** fix the leak, add bounded caches (Caffeine with max size), and alert on post-GC heap trend.

</details>
