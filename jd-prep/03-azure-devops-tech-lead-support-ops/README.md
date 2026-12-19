# Interview Kit — Technical Lead (Support & Operations), Azure DevOps

> **Interviewer kit** (HCLTech, panel TP1). You are taking this interview, not giving it. Use it to run a 45–55 minute round and record feedback per candidate.
> Questions marked **(M)** are moderate, **(T)** are tough. Answers are the points a strong candidate should hit; they don't need every point.

## JD in one line

Azure DevOps administrator / lead: Azure Pipelines (YAML, agents), Boards, Repos, Artifacts, Test Plans, end-to-end integration, security and compliance, PowerShell/Bash, Terraform/ARM, plus GitHub, GitLab and Jenkins pipelines. 5+ years as an Azure developer.

## 50-minute plan

Ask 12 to 15 questions in total: 2 or 3 per section, with the most time on scenarios.

| Time | Section | Questions to pick | What you are checking |
|---|---|---|---|
| 0–5 min | Intro and warm-up | 1–2 | Real hands-on Azure DevOps admin work, not just usage |
| 5–20 min | Pipelines and agents | 3–4 | YAML depth, agents, troubleshooting |
| 20–28 min | Boards, Repos, Artifacts, Test Plans | 2–3 | End-to-end integration |
| 28–33 min | Security and compliance | 2 | Service connections, secrets, approvals |
| 33–38 min | IaC, scripting, other CI tools | 2 | Terraform state, ARM/Bicep, Jenkins/GitHub/GitLab |
| (optional) | Tough bank: Azure, Java/Spring Boot, Kafka | 2–3 | Real Azure developer depth; take time from Boards or IaC |
| 38–50 min | Scenarios | 2–3 | Support and operations thinking, leadership |
| 50–55 min | Candidate questions and close | — | Communication |

```mermaid
flowchart LR
    A["Warm-up<br/>5 min"] --> B["Pipelines & agents<br/>15 min"]
    B --> C["Boards / Repos /<br/>Artifacts / Tests<br/>8 min"]
    C --> D["Security<br/>5 min"]
    D --> E["IaC & CI tools<br/>5 min"]
    E --> F["Scenarios<br/>12 min"]
    F --> G["Close<br/>5 min"]
```

**Scoring (1–5 per area):** 1 = no real experience · 3 = has used it, explains basics · 5 = has set it up, debugged it in production and can explain trade-offs. For a Technical Lead, expect 4 or more in Pipelines, Security and Scenarios.

## Candidate scorecard

Copy this table per interview round. Rating per area: **Good / Average / Not good**. Verdict: **Select / Hold / Reject**.

| Candidate | Warm-up | Pipelines and agents | Boards, Repos, Artifacts | Security | IaC and CI tools | Azure, Java, Kafka | Scenarios | Verdict | Feedback notes |
|---|---|---|---|---|---|---|---|---|---|
| Candidate 1 | | | | | | | | | |
| Candidate 2 | | | | | | | | | |
| Candidate 3 | | | | | | | | | |

---

## 1. Warm-up and experience (0–5 min)

1. **(M) Walk me through the Azure DevOps setup you last owned: how many projects, pipelines, agents and teams?**
    - Good answer: concrete numbers (for example, 40 pipelines, 3 self-hosted agent pools, 6 teams), what they personally configured (org settings, permissions, agent pools, service connections) and what they only used.
    - Red flag: describes only running pipelines someone else built.
2. **(M) What was the most painful production pipeline failure you supported, and what did you change afterwards?**
    - Good answer: clear timeline, root cause, fix, plus a lasting change (runbook, alert, template, retry policy).
3. **(M) As a Support & Operations lead, how do you split time between tickets, improvements and documentation?**
    - Good answer: triage by priority/SLA, a fixed share for automation that removes repeat tickets, runbooks updated after every incident.

## 2. Azure Pipelines and agents (5–20 min)

1. **(M) Classic release pipelines vs YAML multi-stage pipelines: which do you prefer and why?**
    - YAML: lives in the repo, versioned with code, reviewed by PR, reusable through templates, supports environments and approvals.
    - Classic: UI-driven, harder to review and reuse; Microsoft is steering new work to YAML.
2. **(M) Explain the YAML hierarchy: stages, jobs, steps, tasks. What runs in parallel by default?**
    - Stage contains jobs, job contains steps (a step is a task or script). Each job runs on one agent.
    - Stages run in order unless `dependsOn` says otherwise; jobs inside a stage run in parallel if agents are free.
3. **(M) Microsoft-hosted vs self-hosted agents: when do you choose each?**
    - Hosted: no maintenance, clean VM every run, but limited time, no private network access by default, no cache between runs.
    - Self-hosted: needed for private network/VNet access, custom tools, big caches, licensed software or long builds. Cost is patching, scaling and security.
    - Strong extra: Managed DevOps Pools or VM Scale Set agents for auto-scaling self-hosted agents.
4. **(T) How do you set up and secure a self-hosted agent pool for 20 teams?**
    - Agents on VMSS or containers, registered with a PAT or service principal used only at registration; run as a low-privilege service account.
    - Separate pools for prod vs non-prod; pipeline permissions on the pool so only approved pipelines use it.
    - Golden image built with Packer, patched regularly; clean workspace per job; capabilities and demands to route jobs.
5. **(T) What are templates in YAML and how do you use `extends` templates for governance?**
    - Step, job, stage and variable templates remove duplication.
    - `extends` templates force every pipeline to wrap a central, approved template (for example, mandatory security scan). Combine with the "Required template" check on environments or service connections so pipelines that don't extend it can't deploy.
6. **(M) Difference between variables, variable groups, runtime parameters, and `$(var)`, `${{ }}`, `$[ ]` syntax?**
    - `${{ }}`: template expression, resolved at compile time. `$(var)`: macro, resolved at runtime before a task runs. `$[ ]`: runtime expression, used in conditions and to read output variables.
    - Parameters are typed and set at queue time; variable groups are shared across pipelines and can link to Key Vault.
7. **(T) How do you pass a value from one job or stage to another?**
    - Set an output variable: `echo "##vso[task.setvariable variable=ver;isOutput=true]1.2.3"` in a named step.
    - Next job: `dependencies.JobA.outputs['stepName.ver']`; next stage: `stageDependencies.StageA.JobA.outputs['stepName.ver']`.
8. **(T) A pipeline that took 8 minutes now takes 35. How do you investigate?**
    - Compare logs step by step for the slow step; check queue time vs run time (agent shortage vs slow build).
    - Common causes: no dependency cache (use the Cache task), hosted agent throttling, bigger repo (use shallow fetch `fetchDepth`), tests not parallelised, slow artifact upload.
9. **(M) Deployment jobs and environments: what do they give you?**
    - Deployment history per environment, approvals and checks (manual approval, business hours, Azure Monitor alerts, required template), and strategies: runOnce, rolling, canary.

## 3. Boards, Repos, Artifacts, Test Plans (20–28 min)

```mermaid
flowchart LR
    WI["Boards<br/>work item AB#123"] --> PR["Repos<br/>branch + PR<br/>policies"]
    PR --> CI["Pipelines<br/>build + tests"]
    CI --> PKG["Artifacts<br/>feed @local →<br/>@prerelease → @release"]
    PKG --> CD["Pipelines<br/>deploy to<br/>environments"]
    CD -->|status + links| WI
    CI --> TP["Test Plans<br/>results linked<br/>to requirements"]
```

1. **(M) How do you set up Azure Boards for a new Scrum team?**
    - Pick the process (Agile, Scrum, CMMI, Basic) or an inherited custom process; set area paths per team, iteration paths per sprint, team capacity, backlog levels (Epic > Feature > PBI/User Story > Task).
2. **(T) A client wants a custom field and a new work item state. How do you do it without breaking other projects?**
    - Create an inherited process from the system process, add the field/state there, and move only that project to it. System processes can't be edited.
3. **(M) How do you link Boards, Repos and Pipelines end to end?**
    - Branch policy "check for linked work items" on PRs; `AB#123` in commit or PR text links work items (also from GitHub).
    - Pipelines show linked work items per run; releases can update work item state; deployment status shows on the work item.
4. **(M) Which branch policies do you put on `main`?**
    - Minimum reviewers, linked work items, comment resolution, build validation (PR pipeline), status checks such as security scan, limit merge types (squash). No direct pushes.
5. **(M) What is an Azure Artifacts feed, and what are upstream sources?**
    - A private package repository for NuGet, npm, Maven, Python and Universal packages.
    - Upstream sources proxy public registries (npmjs, Maven Central) so packages are cached and saved in the feed; protects against public packages being deleted.
6. **(T) Explain feed views (@local, @prerelease, @release) and how you promote packages.**
    - Every package lands in @local; the pipeline promotes a tested version to @prerelease, then @release. Consumers point to the @release view, so they only get approved versions.
7. **(T) How do you prevent dependency confusion attacks with Artifacts?**
    - One feed with upstreams instead of mixing public and private sources in the client config; internal package names reserved in the feed; upstream behaviour settings so a public package can't override an internal name; lock files.
8. **(M) How do you run automated tests in a pipeline and publish results?**
    - Run tests in the build job, publish with `PublishTestResults@2` (JUnit/TRX) and coverage with `PublishCodeCoverageResults`; fail the build on test failure; show results in the Tests tab and flaky-test detection.
9. **(M) What do Azure Test Plans give you that pipeline tests don't?**
    - Manual and exploratory testing, test suites linked to requirements, test case tracking, traceability from requirement to test result; automated tests can be associated with test cases.

## 4. Security and compliance (28–33 min)

1. **(T) How should a pipeline authenticate to Azure today? Why not a client secret?**
    - Workload identity federation (OIDC) service connection: no secret stored, nothing to rotate or leak.
    - Otherwise a managed identity on self-hosted agents. Client secrets expire and get copied around.
    - Scope the identity to the resource group, not the subscription, with least-privilege RBAC.
2. **(M) Where do you keep secrets, and how do you stop them leaking in logs?**
    - Azure Key Vault linked to a variable group or the `AzureKeyVault@2` task; secret variables are masked in logs.
    - Never echo secrets or pass them as command-line args; secret scanning on repos (GitHub Advanced Security for Azure DevOps).
3. **(M) How do you organise permissions across an organisation?**
    - Entra ID groups mapped to Azure DevOps groups, no individual user grants; project-level Readers/Contributors/Admins; least privilege on pipelines, service connections, agent pools and environments.
    - Restrict PAT scope and lifetime; conditional access; audit log streaming to Log Analytics or Sentinel.
4. **(T) How do you make sure nobody can deploy to production without approval or without the security scan?**
    - Approvals and checks on the prod environment and service connection: manual approval, branch control (only `main`), required template, business hours.
    - Only the prod service connection can touch prod, and only approved pipelines can use it.
5. **(M) What scans belong in a compliant pipeline?**
    - SAST (CodeQL/SonarQube), dependency/SCA scan, secret scan, container image scan, IaC scan (Checkov, tfsec), and SBOM generation. Gate on high severity.
6. **(T) An auditor asks you to prove who deployed what to production last quarter. What do you show?**
    - Environment deployment history (run, commit, who approved), linked work items and PRs, audit log, retention policy set long enough to keep runs and logs.

## 5. IaC, scripting, GitHub, GitLab, Jenkins (33–38 min)

1. **(M) Terraform vs ARM/Bicep: when do you use each?**
    - Terraform: multi-cloud, state file, plan before apply, big module ecosystem.
    - ARM/Bicep: Azure-native, no state file (Azure is the state), new Azure features available on day one. Bicep is the readable form of ARM.
2. **(T) Where do you keep Terraform state for a team, and what can go wrong?**
    - Remote backend in an Azure Storage account with blob lease locking, versioning and soft delete, access through RBAC/OIDC.
    - Risks: two applies at once (locking solves it), secrets stored in state in plain text (protect the storage), drift from manual portal changes (run `plan` on a schedule).
3. **(T) How do you run Terraform safely in a pipeline?**
    - `init` → `validate` → `plan -out=tfplan` in one stage, publish the plan, manual approval on the environment, then `apply tfplan` with the same saved plan.
4. **(M) ARM deployment modes: incremental vs complete?**
    - Incremental adds or updates and leaves other resources alone (default). Complete deletes resources in the resource group that aren't in the template, so it's risky.
5. **(M) Give a PowerShell or Bash script you wrote for operations work.**
    - Look for something real: agent cleanup, bulk permission changes through the REST API or `az devops` CLI, PAT expiry reports. Ask how they handle errors (`set -euo pipefail`, `$ErrorActionPreference = 'Stop'`).
6. **(M) Compare Jenkins, GitHub Actions and GitLab CI with Azure Pipelines.**
    - Jenkins: Jenkinsfile, self-managed server and plugins, more maintenance. GitHub Actions: workflows in `.github/workflows`, marketplace actions, runners. GitLab CI: `.gitlab-ci.yml`, stages and runners. Same ideas: pipeline as code, agents/runners, secrets, environments.
7. **(T) A team is moving 50 Jenkins jobs to Azure Pipelines. How do you plan it?**
    - Inventory jobs, plugins and credentials; group by pattern; build shared YAML templates first; migrate low-risk jobs, run both in parallel for a while, then switch off Jenkins jobs. Move credentials to Key Vault and service connections.

## 5b. Tough bank: Azure, Java/Spring Boot, Kafka, microservices (optional, 8–10 min)

The JD asks for 5+ years as an Azure developer, so use this bank to test real development depth. Take the time from Boards or IaC when the candidate is strong there. All questions are **(T)**.

### Azure

1. **App Service, Container Apps, AKS or Functions: for a 15-service Spring Boot system, which do you pick and why?**
    - App Service: simplest for a few web apps, slots built in. Container Apps: managed containers with KEDA scaling and Dapr, no cluster to run. AKS: full Kubernetes control, needed for complex networking, service mesh or many teams. Functions: event-driven, short work.
    - Strong answer weighs team skill and ops cost, not just features.
2. **Explain how an App Service slot swap works. What can go wrong?**
    - Settings from the target slot are applied to the source, instances warm up, then routing switches. Rollback = swap back.
    - Pitfalls: settings not marked as "deployment slot setting" move with the swap (prod pointing at a test DB), no warm-up path configured, DB schema change that the old version can't read.
3. **How does a Spring Boot app on Azure reach Key Vault and Azure SQL or PostgreSQL without any password?**
    - Managed identity (system- or user-assigned) on the app, RBAC role on Key Vault, Entra ID user for the identity in the database. Spring Cloud Azure starters with `DefaultAzureCredential` and passwordless JDBC.
4. **You added a private endpoint to a storage account and the app now gets timeouts or 403. Why?**
    - DNS still resolves to the public IP: private DNS zone (`privatelink.blob.core.windows.net`) missing or not linked to the VNet; app not VNet-integrated; public access disabled before the private path worked.
5. **Service Bus vs Event Hubs vs Event Grid: when do you use each?**
    - Service Bus: business messages, queues/topics, sessions for ordering, dead-letter, transactions. Event Hubs: high-volume streams and telemetry, partitions, Kafka endpoint. Event Grid: reactive notifications ("blob created"), push delivery.
6. **p95 latency of one API doubled after a release. How do you find the cause with Azure Monitor?**
    - Application Insights end-to-end transaction view and dependency map; KQL on `requests` and `dependencies` grouped by operation and version; compare before and after; check slow SQL, a new outbound call, or thread/connection pool saturation.
7. **AKS pods are stuck in Pending after a deploy. What do you check?**
    - `kubectl describe pod`: insufficient CPU/memory requests, node pool at max, cluster autoscaler blocked, taints/node selectors, PVC not bound in the right zone, quota on the subscription.

### Java and Spring Boot

1. **How does Spring Boot auto-configuration work, and how do you find out why a bean was or wasn't created?**
    - `@SpringBootApplication` enables auto-configuration; Boot 3 loads classes listed in `META-INF/spring/...AutoConfiguration.imports`, each guarded by `@Conditional...` annotations (on class, on missing bean, on property).
    - Debug with `--debug` (conditions report) or the `/actuator/conditions` endpoint.
2. **Give three cases where `@Transactional` silently does not work.**
    - Self-invocation (calling the method from the same class bypasses the proxy); method not public (in older versions) or class final; checked exceptions don't roll back unless `rollbackFor` is set; exception caught inside the method.
3. **A JPA endpoint makes 201 SQL queries for 200 orders. What is happening and how do you fix it?**
    - N+1 problem from lazy associations. Fix with fetch join, `@EntityGraph`, batch fetching, or a DTO projection. Also turn off `spring.jpa.open-in-view` so lazy loading in the view layer doesn't hide it.
4. **Under load, requests hang and logs show `Connection is not available, request timed out`. What do you do?**
    - HikariCP pool exhausted: long transactions, connection leaks (`leakDetectionThreshold`), slow queries, or the pool smaller than the thread count. Fix the cause before increasing pool size; the DB has a connection limit too.
5. **Boot 3 with Java 21 virtual threads: what do you gain and what can bite you?**
    - `spring.threads.virtual.enabled=true` lets blocking I/O scale without big thread pools.
    - Risks: pinning when blocking inside `synchronized` (on Java 21 to 23), ThreadLocal-heavy code, and the DB pool becoming the new limit.
6. **Pods of a Spring Boot app restart in a loop on AKS right after deploy, but the app works locally.**
    - Liveness probe hits before startup finishes (needs a startup probe or longer delay), liveness checking the DB so a DB blip kills all pods, memory limit lower than the JVM's heap. Use separate actuator liveness and readiness groups and `server.shutdown=graceful`.
7. **Production JVM's memory keeps growing until OOMKilled. How do you investigate?**
    - Check whether it's heap or native: heap dump (`jcmd <pid> GC.heap_dump`) and Eclipse MAT for leaks; GC logs; Native Memory Tracking for off-heap; container limit vs `-XX:MaxRAMPercentage`.

### Kafka

1. **Can Kafka give exactly-once processing? Explain how and its limits.**
    - Idempotent producer (default on since Kafka 3.0) stops duplicates from retries; transactions plus consumers with `isolation.level=read_committed` give exactly-once for read-process-write inside Kafka.
    - Writes to an external DB are not covered: you need an idempotent consumer (dedupe key) or the outbox pattern.
2. **How do you guarantee ordering, and what can break it?**
    - Ordering holds only within a partition, so use a good key (for example, orderId). Breaks if you add partitions (key moves), use retries without idempotence, or process in parallel inside the consumer.
3. **Consumer lag keeps growing on one topic. Walk me through it.**
    - Check per-partition lag: one hot partition (bad key) or all? Slow processing per record, frequent rebalances from exceeding `max.poll.interval.ms`, fewer partitions than consumers (extra consumers sit idle). Fix with batching, scaling up to the partition count, tuning `max.poll.records`.
4. **One bad message keeps failing and blocks the partition. What's your design?**
    - Bounded retries, then dead-letter topic. In Spring Kafka: `DefaultErrorHandler` with `DeadLetterPublishingRecoverer`, or non-blocking retry topics (`@RetryableTopic`). Alert on DLT and have a replay tool.
5. **What producer and topic settings stop data loss when a broker dies?**
    - Replication factor 3, `min.insync.replicas=2`, `acks=all`, unclean leader election off. Trade-off: writes fail if two replicas are down.
6. **Moving from self-hosted Kafka to Azure Event Hubs with the Kafka endpoint: what do you check?**
    - Feature support per tier (for example, compaction and transactions are not available in every tier), partition and throughput limits, no broker-level config access, auth via SAS or Entra ID instead of SASL/SCRAM, client config changes (bootstrap on port 9093).

### Microservices design

1. **A service saves an order and must publish an event. How do you avoid the order being saved without the event, or the reverse?**
    - Outbox pattern: write the order and an outbox row in one DB transaction; a relay (poller or Debezium CDC) publishes to Kafka. Consumers stay idempotent.

```mermaid
flowchart LR
    S["Order service"] -->|one DB transaction| DB[("orders +<br/>outbox table")]
    DB --> R["Relay<br/>poller / Debezium"]
    R --> K["Kafka topic"]
    K --> C["Consumers<br/>idempotent"]
```

2. **Payment succeeded but inventory reservation failed in another service. How do you keep data consistent without a distributed transaction?**
    - Saga: choreography (events) or orchestration (a coordinator), with compensating actions such as refund. Each step idempotent, timeouts handled.
3. **One downstream service is slow and takes your whole service down. How do you protect it?**
    - Timeouts on every call, circuit breaker and bulkhead (Resilience4j), retries only with backoff and only for idempotent calls, fallback response, and alerts on breaker state.

## 6. Scenario-based questions (38–50 min)

Pick 2 or 3. Let the candidate talk first, then push with the follow-up.

1. **(T) Friday 6 pm: all pipelines in the org are stuck in "Queued". What do you do, in order?**
    - Check Azure DevOps status page; check agent pool: agents offline, busy or out of parallel jobs; check hosted parallel job limit and billing.
    - Self-hosted: VMSS scale-out failing, agent service stopped, disk full, expired PAT or agent update failure.
    - Communicate to teams, prioritise prod hotfix pipelines, then root cause and runbook.
    - Follow-up: "How do you stop it happening again?" Expect monitoring on pool queue length and agent health, alerts, capacity limits.
2. **(T) A deployment failed halfway through to production and the app is down. Walk me through it.**
    - Restore service first: roll back by redeploying the last good artifact or swapping slots back; don't debug in prod while it's down.
    - Then read the logs, find the failed step, root cause, blameless postmortem, add a gate or smoke test that would have caught it.
3. **(T) A developer committed a storage account key to a repo, and it was pushed. What now?**
    - Rotate the key immediately (removing it from Git is not enough); check access logs for misuse; remove from history if policy requires; enable secret scanning and push protection; move the app to managed identity.
4. **(T) The Azure service connection suddenly fails for every pipeline with an authentication error.**
    - Likely an expired client secret on the service principal or RBAC removed. Check the connection, renew or move to workload identity federation, add an expiry alert. Note it in the runbook.
5. **(M) A build passes on a developer's laptop but fails on the agent.**
    - Different tool or SDK versions, missing env variables or secrets, case-sensitive paths on Linux agents, network/private feed access, cached dependencies. Pin versions and use containers for consistent builds.
6. **(T) `npm install` started failing in all pipelines with 401 from the Artifacts feed.**
    - Feed permissions changed, build service identity lost access to the feed, or `.npmrc` auth missing. Use the `npmAuthenticate` task; give the Project Collection Build Service the Feed Reader role.
7. **(T) Management wants every team on one standard pipeline within 3 months, but teams resist. How do you lead it?**
    - Build shared templates with two or three pilot teams, show faster and safer releases, document and train, then enforce with required template checks. Listen to edge cases instead of forcing one size.
8. **(M) Your support team gets the same "pipeline failing" ticket 30 times a month. What do you do?**
    - Find the top causes, write self-service troubleshooting docs and runbooks, automate the fix (retry, auto-cleanup), add clear error messages, track ticket count afterwards.

## 7. Red flags and closing (50–55 min)

**Red flags**

- Only uses Classic pipelines and can't read YAML.
- Stores secrets as plain pipeline variables or in the repo.
- Has never set up a self-hosted agent or a service connection themselves.
- Debugs production while it's down instead of rolling back first.
- Can't name a single runbook or document they wrote, for a support and operations lead role.

**Closing questions**

- "What would you automate first in your first 30 days here?"
- "Do you have any questions for us?" (good candidates ask about team size, on-call, current tooling and pain points).
