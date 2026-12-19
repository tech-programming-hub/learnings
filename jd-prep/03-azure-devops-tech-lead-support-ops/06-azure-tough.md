# 06 — Tough bank: Azure (optional)

### Q1. (T) App Service, Container Apps, AKS or Functions: for a 15-service Spring Boot system, which do you pick and why?

**Key points:** App Service = simplest, slots; Container Apps = managed containers, KEDA, Dapr; AKS = full control; Functions = event-driven. Weigh team skill and ops cost.

<details><summary>Detailed answer</summary>

| | App Service | Container Apps | AKS | Functions |
|---|---|---|---|---|
| Unit | Web app (code or container) | Container | Pod / any K8s workload | Function |
| Ops effort | Lowest | Low (serverless, no cluster) | Highest (upgrades, node pools, add-ons) | Lowest |
| Scaling | Rules on plan, per plan | KEDA (HTTP, queue, Kafka), scale to zero | HPA, KEDA, cluster autoscaler | Event-driven, scale to zero |
| Service-to-service | Via public/private URLs | Built-in ingress, service discovery, Dapr | Services, ingress, service mesh | Bindings/triggers |
| Best for | A few web apps/APIs | Microservices without K8s skills | Many teams, complex networking, mesh, custom operators | Short event processing |

**Typical strong answer for 15 Spring Boot services:**

"If the team has no Kubernetes experience, **Container Apps**: each service is a container app in one environment, internal ingress for service-to-service calls, KEDA scaling on HTTP and Kafka/Service Bus lag, revisions for blue/green. If the company already runs AKS with a platform team, or needs service mesh, network policies, or custom operators, **AKS**. App Service works but 15 apps means managing 15 sets of slots and settings and less natural service-to-service networking."

Also listen for: Spring Boot cold start on scale-to-zero (keep min replicas ≥ 1 for latency-sensitive APIs), and Azure Spring Apps being retired (so not a new choice).

</details>

### Q2. (T) Explain how an App Service slot swap works. What can go wrong?

**Key points:** target slot settings applied to source, warm-up, then routing switch; rollback = swap back. Pitfalls: non-sticky settings, no warm-up, incompatible DB schema.

<details><summary>Detailed answer</summary>

**How swap works (staging → production):**

1. Settings from the **production** slot that are marked as **deployment slot settings** ("sticky") stay with production; the staging slot's instances are restarted with production's sticky settings applied.
2. Azure **warms up** every staging instance by calling the root (or `applicationInitialization` / `WEBSITE_SWAP_WARMUP_PING_PATH`) and waits for responses.
3. When all instances are warm, the **routing rules switch**: staging's instances now serve production traffic. No cold start for users.
4. The old production code is now in the staging slot, so **rollback = swap again**.

**Swap with preview** pauses after step 1 so you can test staging with production settings before completing.

**What goes wrong:**

- A setting **not** marked as slot setting (for example `DB_CONNECTION`) moves with the code, so production starts using the staging database. Connection strings and environment-specific keys must be sticky.
- No warm-up path, so the app is swapped in before Spring Boot has finished starting (first requests slow or failing). Set the warm-up ping path to a health endpoint.
- **Database migrations:** the new version changed the schema in a breaking way; swapping back doesn't undo the schema. Use backward-compatible (expand/contract) migrations.
- Things that don't swap (some settings like scale, WebJobs schedules, managed identity per slot) surprise people.
- Auto swap enabled on a slot where tests should have run first.

</details>

### Q3. (T) How does a Spring Boot app on Azure reach Key Vault and Azure SQL or PostgreSQL without any password?

**Key points:** managed identity; RBAC on Key Vault; Entra ID user for the identity in the DB; Spring Cloud Azure, `DefaultAzureCredential`, passwordless JDBC.

<details><summary>Detailed answer</summary>

**1. Identity:** enable a **managed identity** on the App Service, Container App or AKS workload (on AKS: **workload identity** with a federated credential on a user-assigned identity). User-assigned is preferred when several apps share it or for faster setup in IaC.

**2. Key Vault:** give the identity the **Key Vault Secrets User** role (RBAC mode). In Spring Boot:

```yaml
spring:
  cloud:
    azure:
      keyvault:
        secret:
          property-sources[0]:
            endpoint: https://kv-payments-prod.vault.azure.net/
```

With the `spring-cloud-azure-starter-keyvault-secrets` starter, secrets load as Spring properties. Auth uses `DefaultAzureCredential`, which picks the managed identity in Azure and the developer's Azure CLI login locally.

**3. Database:** enable Entra ID authentication on Azure SQL / PostgreSQL Flexible Server, create a database user for the managed identity (for example `CREATE USER [app-payments-mi] FROM EXTERNAL PROVIDER;` in SQL), and grant only the needed roles. In Spring Boot:

```yaml
spring:
  datasource:
    url: jdbc:postgresql://pg-prod.postgres.database.azure.com:5432/payments?sslmode=require
    username: app-payments-mi
    azure:
      passwordless-enabled: true
```

The Spring Cloud Azure JDBC starter fetches short-lived Entra tokens and refreshes them, so there is no password anywhere.

Points to probe: token expiry with connection pools (the plugin handles new connections; long-lived connections are fine because auth happens at connect time); local development without managed identity; least privilege (no db_owner).

</details>

### Q4. (T) You added a private endpoint to a storage account and the app now gets timeouts or 403. Why?

**Key points:** DNS still resolves to public IP; private DNS zone missing or not linked; app not VNet-integrated; public access disabled too early.

<details><summary>Detailed answer</summary>

**How it should work:** the private endpoint puts a private IP for the storage account inside your VNet. The name `mystore.blob.core.windows.net` must resolve (through a CNAME to `mystore.privatelink.blob.core.windows.net`) to that **private IP** for clients in the VNet.

**Common causes:**

1. **DNS:** the private DNS zone `privatelink.blob.core.windows.net` wasn't created, has no A record, or **isn't linked to the VNet** the app uses. The app resolves the public IP; public network access is disabled, so it gets **403** (or a timeout if a firewall blocks it).
2. **Custom DNS servers** (on-prem DNS or a hub DNS forwarder) that don't forward `privatelink` zones to Azure DNS (168.63.129.16), or no Azure DNS Private Resolver set up.
3. **App not in the VNet:** App Service without **VNet integration**, or with VNet integration but not routing all traffic / not using the VNet's DNS.
4. **Wrong sub-resource:** private endpoint created for `blob` but the app uses `file`, `queue` or `dfs`.
5. **NSG/UDR/firewall** in a hub-and-spoke setup blocking the traffic.

**How to debug:** from inside the app (Kudu console or a debug pod) run `nslookup mystore.blob.core.windows.net`. A public IP in the answer = DNS problem. Then `tcpping`/`nc -vz` to port 443 to test connectivity.

Strong answer adds: in a landing zone, private DNS zones are centralised in the hub and linked to spokes, often created by Azure Policy automatically.

</details>

### Q5. (T) Service Bus vs Event Hubs vs Event Grid: when do you use each?

**Key points:** Service Bus = business messages, sessions, DLQ, transactions; Event Hubs = high-volume streams, partitions, Kafka; Event Grid = reactive notifications, push.

<details><summary>Detailed answer</summary>

| | Service Bus | Event Hubs | Event Grid |
|---|---|---|---|
| Model | Message broker (queues, topics/subscriptions) | Event streaming (partitioned log) | Event routing (pub/sub notifications) |
| Typical payload | Commands, orders, business transactions | Telemetry, clickstream, logs, millions/sec | "Something happened" (blob created, resource changed) |
| Delivery | Pull, competing consumers, lock + complete | Pull, consumers track their own offset; replay possible | Push to handlers (webhook, Function, queue) |
| Ordering | FIFO with **sessions** | Per partition | Not guaranteed |
| Failure handling | Dead-letter queue, retries, deferral, duplicate detection | Consumer re-reads from offset | Retries, dead-letter to storage |
| Transactions | Yes | No | No |
| Kafka API | No | Yes (Standard and above) | No |

**Rules of thumb:**

- "This order must be processed exactly once and failures handled" → **Service Bus**.
- "We ingest 50k IoT readings per second and several systems read them" → **Event Hubs**.
- "When a file lands in storage, trigger processing" → **Event Grid** (often into a Function or a Service Bus queue).

Combinations are common: Event Grid → Service Bus queue → worker.

</details>

### Q6. (T) p95 latency of one API doubled after a release. How do you find the cause with Azure Monitor?

**Key points:** Application Insights transaction view and dependency map; KQL on requests/dependencies by operation and version; check SQL, new outbound calls, pool saturation.

<details><summary>Detailed answer</summary>

**1. Confirm and scope:** Application Insights → Performance: which operation (endpoint) got slower, since when, all instances or one?

**2. Compare before and after with KQL:**

```kusto
requests
| where timestamp > ago(2d) and name == "GET /api/orders"
| summarize p95 = percentile(duration, 95), count() by bin(timestamp, 1h), application_Version
| render timechart
```

**3. Find which dependency got slower:**

```kusto
dependencies
| where timestamp > ago(1d)
| where operation_Name == "GET /api/orders"
| summarize p95 = percentile(duration, 95), calls = count() by target, name
| order by p95 desc
```

**4. Look at a slow example:** end-to-end transaction details show the timeline of SQL calls, HTTP calls and time spent in the app itself.

**Usual findings:**

- A new SQL query or missing index (N+1 queries show as many small dependency calls).
- A new synchronous call to another service.
- **Thread or connection pool saturation:** app time high but dependencies fast; check JVM metrics (Application Insights Java agent collects them), HikariCP pending connections.
- Resource limits: CPU throttling in containers, GC pauses.
- Cold instances after scale-out.

**5. Prevent:** alert on p95 per operation, and add a performance smoke test in the pipeline before swap/rollout.

</details>

### Q7. (T) AKS pods are stuck in Pending after a deploy. What do you check?

**Key points:** `kubectl describe pod` events; resources vs capacity; autoscaler limits; taints/selectors/affinity; PVC zone; quota.

<details><summary>Detailed answer</summary>

**Pending** means the scheduler can't place the pod on any node. Start with:

```bash
kubectl describe pod <pod> -n <ns>     # read the Events at the bottom
kubectl get nodes -o wide
kubectl top nodes
kubectl get events -n <ns> --sort-by=.lastTimestamp
```

**Common causes from the events:**

| Event message | Cause | Fix |
|---|---|---|
| `Insufficient cpu` / `Insufficient memory` | Requests too high or nodes full | Right-size requests; let the cluster autoscaler add nodes |
| Autoscaler not scaling | Node pool at max count, or **subscription vCPU quota** reached, or VM size not available in the zone | Raise max count / quota; another VM size |
| `node(s) had untolerated taint` | Pod lacks a toleration (for example, system pool taint, GPU pool) | Add toleration or target the right pool |
| `didn't match Pod's node affinity/selector` | `nodeSelector` or affinity points to a label no node has | Fix labels or selector |
| `pod has unbound immediate PersistentVolumeClaims` / volume node affinity conflict | PVC not bound, or Azure Disk in another availability zone | Use `WaitForFirstConsumer` storage class; zone-aware design |
| Too many pods | Node's max pods reached (Azure CNI IP limits, subnet out of IPs) | Bigger subnet, CNI Overlay, more nodes |

Also check **ResourceQuota** and **LimitRange** in the namespace, and **PodDisruptionBudgets** blocking node drains during upgrades.

Strong candidates distinguish Pending (scheduling) from **ContainerCreating** (image pull, volume mount) and **CrashLoopBackOff** (app starts and dies).

</details>
