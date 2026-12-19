# 04 — Security and compliance (28–33 min)

### Q1. (T) How should a pipeline authenticate to Azure today? Why not a client secret?

**Key points:** workload identity federation (OIDC) service connection, no stored secret; or managed identity on self-hosted agents; least-privilege RBAC scoped to the resource group.

<details><summary>Detailed answer</summary>

**Recommended: Azure Resource Manager service connection with workload identity federation.**

- Azure DevOps issues a short-lived OIDC token for each pipeline job. Entra ID trusts tokens from that specific service connection (a **federated credential** on an app registration or a user-assigned managed identity) and swaps it for an Azure access token.
- **No secret exists**, so nothing can leak, nothing expires at 2 am, and nothing needs rotating.
- Existing secret-based connections can be converted in place.

**Alternative:** on self-hosted agents in Azure, a **managed identity** assigned to the agent VM/VMSS. Downside: every pipeline on that agent gets the same identity, so pool permissions matter.

**Why not a client secret:** it is a long-lived password. It expires (pipelines suddenly fail), it can be copied out of logs or scripts, and rotation is manual work.

**Least privilege:**

- One service connection per environment (dev, test, prod), each scoped to its **resource group**, not the subscription.
- Give the narrowest role that works (for example, Website Contributor, AcrPush, or a custom role) instead of Contributor or Owner.
- Don't tick "Grant access permission to all pipelines"; authorise pipelines one by one, and add approvals and checks on the prod connection.

</details>

### Q2. (M) Where do you keep secrets, and how do you stop them leaking in logs?

**Key points:** Key Vault linked to a variable group or `AzureKeyVault@2`; secret variables masked; never echo secrets; secret scanning on repos.

<details><summary>Detailed answer</summary>

**Storage**

- **Azure Key Vault** is the source of truth. Pipelines read it through a **variable group linked to Key Vault**, or the `AzureKeyVault@2` task with a filter of only the secrets that job needs.
- Better still, apps read secrets at runtime through **managed identity**, so secrets never pass through the pipeline at all.
- Secret pipeline variables (padlock) are encrypted and masked, but Key Vault gives rotation, access policies/RBAC and audit logs.

**Leak prevention**

- Secrets are **masked** (`***`) in logs, but masking fails if the secret is transformed (base64, split, URL-encoded). Don't print them, and don't pass them as command-line arguments (they can show up in process lists).
- Secret variables are **not** passed to scripts automatically as environment variables; map them explicitly with `env:` only in the step that needs them.
- **Fork PRs:** secrets are not given to builds from forks by default; keep it that way.
- **Scanning:** GitHub Advanced Security for Azure DevOps (secret scanning with **push protection**) or tools like gitleaks in PR builds, to block secrets before they enter the repo.
- **Review:** restrict who can edit pipelines and variable groups; audit Library changes.

</details>

### Q3. (M) How do you organise permissions across an organisation?

**Key points:** Entra ID groups mapped to Azure DevOps groups, no individual grants; least privilege on pipelines, connections, pools, environments; short-lived scoped PATs; conditional access; audit streaming.

<details><summary>Detailed answer</summary>

- **Identity:** connect the organisation to **Entra ID**. Conditional access (MFA, compliant device) applies. Disable or restrict external guest access.
- **Groups, not people:** create Entra ID groups (for example `ADO-Payments-Contributors`) and add them to Azure DevOps security groups (Project Readers, Contributors, Build Administrators, Project Administrators). Joiners and leavers are handled in Entra ID.
- **Least privilege per object:** separate permissions on repos (who can bypass policies, force push), pipelines (who can edit/queue), service connections (user and pipeline permissions), agent pools, environments and variable groups.
- **Org-level settings:** limit who can create projects, disable public projects, restrict creation of Classic pipelines, set "limit job authorization scope to current project" so pipeline tokens can't read other projects.
- **PATs:** policy for maximum lifetime and scopes; prefer Entra tokens and service principals for automation; admins can revoke leaked PATs.
- **Access levels:** Stakeholder (free, Boards only), Basic, Basic + Test Plans; review licences quarterly.
- **Audit:** turn on auditing and **audit streaming** to Log Analytics, Splunk or Sentinel, with alerts on risky events (policy bypass, permission changes, PAT creation by admins).

</details>

### Q4. (T) How do you make sure nobody can deploy to production without approval or without the security scan?

**Key points:** approvals and checks on prod environment and service connection (manual approval, branch control, required template, business hours); only approved pipelines can use the prod connection.

<details><summary>Detailed answer</summary>

Controls stack up on the **protected resources** (prod environment, prod service connection, prod agent pool, prod variable group), because those are what every deployment must use:

| Check | What it enforces |
|---|---|
| Approvals | Named approvers (a group), approver can't be the person who queued the run |
| Branch control | Only runs from `refs/heads/main` (or `release/*`) can use the resource |
| Required template | The pipeline must `extends` the approved template that contains the security scan |
| Business hours | No deployments outside the change window |
| Azure Monitor alerts / REST / Azure Function checks | Block if prod is unhealthy or a change ticket (ServiceNow) isn't approved |
| Exclusive lock | One deployment at a time |

Plus:

- **Pipeline permissions:** the prod service connection is authorised only for specific pipelines.
- **Branch policies** on `main` so code only gets there through reviewed PRs with passing PR builds.
- **No one has Azure portal write access to prod** for routine work; changes go through the pipeline (break-glass account for emergencies, audited).

The point a lead should make: if the scan lives in a template that the prod resources **require**, skipping the scan is impossible, not just against the rules.

</details>

### Q5. (M) What scans belong in a compliant pipeline?

**Key points:** SAST, SCA/dependency, secret scan, container image scan, IaC scan, SBOM; gate on high severity.

<details><summary>Detailed answer</summary>

| Scan | Finds | Example tools |
|---|---|---|
| SAST | Bugs in your own code (SQL injection, XSS) | CodeQL (GitHub Advanced Security for Azure DevOps), SonarQube, Checkmarx |
| SCA / dependency | Known CVEs and licence issues in libraries | Dependabot, OWASP Dependency-Check, Snyk, Mend |
| Secret scan | Keys and passwords in code | GHAzDO secret scanning, gitleaks |
| Container scan | CVEs in base images and OS packages | Trivy, Microsoft Defender for Containers, Grype |
| IaC scan | Insecure Terraform/Bicep (public storage, open NSG) | Checkov, tfsec/Trivy, PSRule for Azure |
| DAST | Runtime issues in a running test app | OWASP ZAP |
| SBOM | List of all components, for audits and incident response | Microsoft SBOM tool, Syft |

How a lead runs it:

- Fast scans (secrets, SAST incremental, SCA) on every PR; heavier ones (DAST, full SAST) on main or nightly.
- **Quality gate:** fail on Critical/High; Medium creates work items with an SLA.
- Results go to one place (GHAzDO dashboard, Defender for Cloud DevOps security) so security can see trends.
- An exception process with expiry dates, not permanent ignores.

</details>

### Q6. (T) An auditor asks you to prove who deployed what to production last quarter. What do you show?

**Key points:** environment deployment history (run, commit, approver), linked work items and PRs, audit log, retention long enough.

<details><summary>Detailed answer</summary>

A strong candidate walks the evidence chain:

1. **Environment history** for `prod`: each deployment with date, pipeline run, who queued it, who approved it (approval record with comments) and the result.
2. **Run details:** the exact commit SHA and artifact version deployed, logs of every step, and the scan results from that run.
3. **Traceability:** work items and PRs linked to that run, the PR reviewers and the branch policies that were enforced.
4. **Change records:** link to the ServiceNow/Jira change ticket if a check enforced it.
5. **Audit log:** permission changes, policy bypasses and service connection changes during the period (streamed to Log Analytics/Sentinel for long retention).
6. **Azure side:** Activity Log showing changes made by the prod service connection's identity, proving changes came only from pipelines.

**What makes this possible:** retention policies set long enough (default run retention is too short for audits, so production runs are retained longer or "retained forever" by a step in the pipeline), and audit logs exported because the built-in audit log retention is limited.

Export: Analytics views or REST API to produce a CSV report per quarter.

</details>
