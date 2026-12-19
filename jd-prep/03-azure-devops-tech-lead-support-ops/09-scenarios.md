# 09 — Scenario-based questions (38–50 min)

Pick 2 or 3. Let the candidate talk first, then push with the follow-up.

### Q1. (T) Friday 6 pm: all pipelines in the org are stuck in "Queued". What do you do, in order?

**Key points:** status page; agent pools (offline, busy, parallel job limit, billing); self-hosted causes; communicate and prioritise hotfixes; then root cause, monitoring, runbook.

<details><summary>Detailed answer</summary>

**First 10 minutes: scope and communicate**

1. Check **Azure DevOps status** (status.dev.azure.com) for an incident in your region.
2. Is it **all** pipelines or only those on one pool? Hosted only, self-hosted only, or both?
3. Post in the incident channel: "Pipelines queued org-wide, investigating, next update in 15 minutes."

**Diagnose by pool type**

- **Microsoft-hosted stuck:** Organization settings → Parallel jobs: are all hosted parallel jobs in use (a runaway pipeline or a big matrix eating them)? Is billing/the Azure subscription linked for paid parallel jobs still valid (expired card, subscription disabled, spending limit)? Cancel runaway runs.
- **Self-hosted stuck:** Agent pools → agents **offline**? Then check: VMSS/Managed DevOps Pool scale-out failing (quota, image deleted, subnet out of IPs), agent service stopped after a Windows update, **disk full**, the agent failed to auto-update (blocked proxy), registration token/PAT expired, network/firewall change blocking `dev.azure.com`.
- **Demands mismatch:** a template change added a demand no agent satisfies, so jobs wait forever.
- **Checks waiting:** runs show "waiting" because an approval or exclusive lock is blocking, not agent capacity.

**Mitigate:** prioritise production hotfix pipelines (temporarily move them to hosted agents if self-hosted is down), cancel non-urgent queued runs.

**Afterwards:** root cause analysis, blameless postmortem, monitoring on **queue time and agents online**, alerts on billing/parallel job usage, a runbook "pipelines stuck in queue".

What separates a lead: they communicate early and think about the business (who is blocked from releasing), not only the technical fix.

</details>

### Q2. (T) A deployment failed halfway through to production and the app is down. Walk me through it.

**Key points:** restore service first (redeploy last good artifact / swap back); don't debug prod while down; then logs, root cause, postmortem, add a gate or smoke test.

<details><summary>Detailed answer</summary>

**Phase 1: restore (minutes)**

- Declare an incident, name an incident lead, inform stakeholders.
- **Roll back** to the last known good state:
  - App Service with slots: **swap back**.
  - AKS: `kubectl rollout undo deployment/<name>` or redeploy the previous image tag through the pipeline (re-run the last successful release).
  - Pipeline approach: re-run the deploy stage of the previous successful run, which uses the previous artifact.
- If the database was migrated, check whether the old version still works with the new schema. If not, roll forward with a fix or restore, which is why expand/contract migrations matter.
- Confirm recovery with health checks and real traffic metrics.

**Phase 2: understand (hours)**

- Logs of the failed run: which step failed and why (timeout, auth error, config missing, partial deploy across multiple services).
- Why did prod go down from a *halfway* deploy? Usually no health gate between steps, or in-place deployment without slots/rolling.

**Phase 3: prevent**

- Blameless postmortem with timeline and actions.
- Pipeline improvements: deploy to a slot or use rolling/canary, **post-deployment smoke tests** that trigger automatic rollback, Azure Monitor alert check on the environment, backward-compatible DB migrations, a documented rollback runbook that's tested.

Red flag: "I'd SSH into the server and fix it live" or spending the first hour debugging while users are down.

</details>

### Q3. (T) A developer committed a storage account key to a repo, and it was pushed. What now?

**Key points:** rotate the key immediately; check access logs; clean history if policy requires; enable secret scanning + push protection; move to managed identity.

<details><summary>Detailed answer</summary>

**Treat it as compromised the moment it was pushed.** Deleting the line or the commit doesn't help: clones, forks, PR caches and CI logs may already have it.

**Immediately:**

1. **Rotate the key:** storage accounts have two keys. Move apps to key2 (or better, a fresh SAS/managed identity), then **regenerate key1**. Update Key Vault and any app settings that used it.
2. **Check for misuse:** storage account diagnostic logs / Log Analytics for access from unknown IPs during the exposure window; Defender for Storage alerts.
3. **Inform security** per incident process; assess what data the account holds.

**Clean up:**

4. Remove the secret from the code and, if policy requires, from **history** (`git filter-repo` or BFG, then force-push with admin approval, and ask everyone to re-clone). This is hygiene, not the fix; rotation is the fix.

**Prevent:**

5. Enable **secret scanning with push protection** (GitHub Advanced Security for Azure DevOps), so pushes with secrets are blocked.
6. Remove the need for keys: **managed identity** + RBAC (Storage Blob Data Contributor) and `disableLocalAuth` / "Allow storage account key access = disabled" where possible.
7. Pre-commit hooks (gitleaks) and a short developer training.

</details>

### Q4. (T) The Azure service connection suddenly fails for every pipeline with an authentication error.

**Key points:** expired client secret or RBAC removed; check connection; renew or convert to workload identity federation; expiry alert; runbook.

<details><summary>Detailed answer</summary>

**Typical error:** `AADSTS7000222: The provided client secret keys are expired` or `AuthorizationFailed ... does not have authorization to perform action`.

**Diagnose:**

- Project settings → Service connections → open it → **Verify**. It tells you whether authentication or authorisation fails.
- **Authentication failure (AADSTS…):** client secret expired, app registration deleted, or certificate expired. Check the app registration's "Certificates & secrets" in Entra ID.
- **Authorisation failure:** the service principal lost its role assignment (someone cleaned up RBAC, resource group recreated), or Azure Policy now denies an action.
- Conditional access policies applied to workload identities can also block it.

**Fix:**

- Best fix: **convert the connection to workload identity federation** (there's a "Convert" option for existing secret-based connections). No secret, nothing to expire again.
- Otherwise create a new secret and update the connection.
- Restore role assignments through IaC, not by hand.

**Prevent:**

- A scheduled check (script with Graph API) that reports secrets expiring in the next 30 days.
- Role assignments managed in Terraform/Bicep so they can't silently disappear.
- Runbook entry for "service connection auth failure".

</details>

### Q5. (M) A build passes on a developer's laptop but fails on the agent.

**Key points:** tool/SDK version differences; missing env vars/secrets; Linux case-sensitivity; network/private feed access; local cache hides missing deps. Pin versions, use containers.

<details><summary>Detailed answer</summary>

**Compare the two environments systematically:**

| Difference | Example | Fix |
|---|---|---|
| Tool versions | Laptop JDK 21, agent default JDK 17; Node 20 vs 18 | Pin with `JavaToolInstaller`/`UseNode@1`, Maven toolchains, `.nvmrc` |
| OS | Windows laptop, Linux agent: `MyClass.java` vs `myclass.java` imports, path separators, line endings | Consistent naming, `.gitattributes` |
| Local cache | Dependency in `~/.m2` locally but not in the feed | Build locally with a clean cache; publish missing package to the feed |
| Feed access | Agent can't authenticate to Azure Artifacts or reach a private feed | `MavenAuthenticate`/`npmAuthenticate` tasks, feed permissions for the build service |
| Env vars / secrets | Laptop has `.env` file not in repo | Variable groups / Key Vault |
| Uncommitted files | Generated file exists locally, not in git | `git status` clean check |
| Tests | Depend on time zone, locale, order, or local DB | Make tests hermetic (Testcontainers) |
| Resources | Agent has less memory: OOM in tests, Gradle daemon killed | Larger agent or tune JVM options |

**Best long-term fix:** build inside a **container** (`container:` in the job, or Dev Containers locally) so laptop and agent use the same image. And reproduce by running the exact pipeline command locally.

</details>

### Q6. (T) `npm install` started failing in all pipelines with 401 from the Artifacts feed.

**Key points:** build identity lost feed access, or `.npmrc` auth missing; use `npmAuthenticate`; grant the build service Feed Reader (or Collaborator for upstream saves).

<details><summary>Detailed answer</summary>

**What 401 means:** the pipeline's identity isn't authenticated or isn't allowed on that feed.

**Check in order:**

1. **Was anything changed?** Feed permissions edited, feed moved from organisation to project scope, a new project using an existing feed, or the org setting "Limit job authorization scope to current project" turned on (then the **project** build service identity needs access to an org-scoped or other-project feed).
2. **Feed permissions:** Artifacts → Feed settings → Permissions. The build identity (`<Project> Build Service (<org>)` or `Project Collection Build Service`) needs **Feed Reader**; to save packages from upstream sources on first use it needs **Feed and Upstream Reader (Collaborator)**.
3. **Authentication step:** the pipeline must run `npmAuthenticate@0` before `npm ci`, pointing to the `.npmrc` in the repo:

```yaml
- task: npmAuthenticate@0
  inputs:
    workingFile: .npmrc
- script: npm ci
```

4. **.npmrc changed:** someone replaced the registry URL or added `always-auth` for a different registry; a personal token was committed and then revoked.
5. **Upstream:** a 401 or 403 only on public packages could be an upstream problem, or a package blocked by upstream behaviour settings.

**Why "all pipelines at once" matters:** points to a central change (permissions or org setting), not a code change in one repo. Check the **audit log** for recent feed permission changes.

</details>

### Q7. (T) Management wants every team on one standard pipeline within 3 months, but teams resist. How do you lead it?

**Key points:** pilot with 2–3 teams; show results; templates + docs + training; enforce with required template checks; listen to edge cases.

<details><summary>Detailed answer</summary>

A strong answer mixes technical and people leadership:

**Understand first (weeks 1–2)**

- Talk to each team: why do they resist? Usually fear of slower builds, losing flexibility, or migration effort in the middle of delivery.
- Inventory current pipelines and their real differences.

**Build with, not for, the teams (weeks 2–6)**

- Design `extends` templates with **parameters for legitimate differences** (language, test commands, deploy target), and fixed parts for non-negotiables (security scan, SBOM, approvals).
- **Pilot with 2–3 willing teams**, including one sceptical but respected team. Measure before/after: build time, deployment frequency, failed deployments.

**Scale (weeks 6–12)**

- Publish results ("pilot teams deploy 2× more often, zero failed prod deploys from missing scans").
- Self-service docs, a migration guide, office hours, a template champion in each team.
- Migrate in waves; the platform team does the first migration *with* each team.
- **Enforce last:** once most teams are on it, turn on "Required template" checks on prod environments so the remaining pipelines must migrate.

**Keep it alive**

- Template versioning and a change process (RFC/PR to the template repo), so teams can contribute improvements.
- Exception process with a time limit.

Red flag: "I'd just force it from day one" or the opposite, "let each team decide".

</details>

### Q8. (M) Your support team gets the same "pipeline failing" ticket 30 times a month. What do you do?

**Key points:** find the top causes; runbooks and self-service docs; automate the fix; clearer errors; measure afterwards.

<details><summary>Detailed answer</summary>

**1. Data first:** categorise the last 3 months of tickets (tag them in Boards/ServiceNow). Typically a few causes make up most tickets, for example: agent disk full, expired credentials, flaky tests, feed 401s, wrong variable values.

**2. Fix by type:**

| Cause | Permanent fix |
|---|---|
| Agent disk full | Workspace cleanup, ephemeral agents, disk alert |
| Expired secrets | Workload identity federation, expiry reports |
| Flaky tests | Flaky test detection, quarantine list, owners to fix |
| Feed/auth errors | Standard template with authenticate tasks |
| User error (wrong parameter) | Runtime parameters with allowed values, validation step with a clear message |

**3. Self-service:** a "pipeline troubleshooting" wiki page with the top 10 errors, what they mean and how to fix them; link to it from pipeline failure messages (a final step `condition: failed()` that prints "see wiki: …").

**4. Automation:** auto-retry for known transient failures (network blips), automated agent health checks, a bot that answers common questions in the Teams channel.

**5. Measure:** tickets per category per month; goal, for example, 30 → under 10 in a quarter. Report it, because it shows the value of the support team's improvement time.

</details>
