# 05 — IaC, scripting, GitHub, GitLab, Jenkins (33–38 min)

### Q1. (M) Terraform vs ARM/Bicep: when do you use each?

**Key points:** Terraform = multi-cloud, state file, plan/apply, modules. ARM/Bicep = Azure-native, no state file, new features on day one; Bicep is readable ARM.

<details><summary>Detailed answer</summary>

| | Terraform | Bicep / ARM |
|---|---|---|
| Clouds | Azure, AWS, GCP, plus SaaS (GitHub, Datadog) | Azure only |
| State | Own state file (must store and lock it) | No state file; Azure itself is the state |
| Preview | `terraform plan` | `what-if` (`az deployment group what-if`) |
| New Azure features | Wait for the azurerm provider (or use the azapi provider) | Available as soon as the API version exists |
| Language | HCL, big module registry | Bicep (compiles to ARM JSON); ARM JSON is verbose |
| Drift | `plan` shows drift against state | `what-if` against live resources; deployment stacks help manage deletions |

**When to use which**

- **Terraform:** multi-cloud or many non-Azure providers, a team that already knows HCL, need for a strong module ecosystem.
- **Bicep:** Azure-only shop, want day-zero Azure features and no state file to manage. Use Bicep rather than raw ARM JSON for new work.
- **ARM JSON:** mainly to read or maintain older templates, or exported templates.

A strong candidate doesn't call one "better"; they pick by context and standardise on one per organisation where possible.

</details>

### Q2. (T) Where do you keep Terraform state for a team, and what can go wrong?

**Key points:** remote backend in Azure Storage with lease locking, versioning, soft delete, RBAC/OIDC; risks: concurrent applies, secrets in state, drift.

<details><summary>Detailed answer</summary>

**Setup**

```hcl
terraform {
  backend "azurerm" {
    resource_group_name  = "rg-tfstate"
    storage_account_name = "sttfstateprod01"
    container_name       = "tfstate"
    key                  = "payments/prod.tfstate"
    use_azuread_auth     = true     # RBAC, no storage keys
    use_oidc             = true     # workload identity from the pipeline
  }
}
```

- One state file **per environment and component** (small blast radius).
- Storage account: **blob versioning**, **soft delete**, a resource lock against deletion, private endpoint or restricted firewall, access only by the pipeline identity (Storage Blob Data Contributor).

**What can go wrong**

- **Two applies at once:** azurerm backend uses a **blob lease** as the lock. If a run crashes, the lease can stay; `terraform force-unlock` only after checking nobody is running.
- **Secrets in state:** state stores values in plain text (passwords, keys). Protect the storage account like a secret store.
- **Drift:** someone changes a resource in the portal. Run `terraform plan` on a schedule and alert on changes; remove portal write access in prod.
- **Corrupted or lost state:** restore from blob version history.
- **Refactoring:** renaming resources destroys and recreates them unless you use `moved` blocks or `terraform state mv`.

</details>

### Q3. (T) How do you run Terraform safely in a pipeline?

**Key points:** init → validate → plan -out → publish plan → approval → apply the saved plan.

<details><summary>Detailed answer</summary>

```yaml
stages:
- stage: Plan
  jobs:
  - job: Plan
    steps:
    - script: terraform fmt -check && terraform init -input=false
    - script: terraform validate
    - script: checkov -d .                    # IaC security scan
    - script: terraform plan -input=false -out=tfplan
    - publish: tfplan                         # keep the exact plan
      artifact: tfplan

- stage: Apply
  dependsOn: Plan
  jobs:
  - deployment: Apply
    environment: prod-infra                   # manual approval here
    strategy:
      runOnce:
        deploy:
          steps:
          - checkout: self
          - download: current
            artifact: tfplan
          - script: terraform init -input=false && terraform apply -input=false $(Pipeline.Workspace)/tfplan/tfplan
```

Why each part matters:

- **Saved plan:** the apply runs exactly what the approver reviewed. If the state changed after the plan, apply fails instead of doing something unreviewed.
- **Approval** on the environment, with the plan output posted to the PR or run summary so reviewers see destroys clearly.
- **PR pipeline** runs `plan` only, never `apply`.
- **Pinned versions:** `required_version` and provider versions in `.terraform.lock.hcl`.
- **Auth:** workload identity federation; no client secret in variables.
- Fail or require extra approval if the plan contains **destroy** actions on critical resources.

</details>

### Q4. (M) ARM deployment modes: incremental vs complete?

**Key points:** incremental (default) adds/updates and leaves others; complete deletes resources not in the template.

<details><summary>Detailed answer</summary>

- **Incremental (default):** resources in the template are created or updated. Resources in the resource group that are **not** in the template are left alone.
- **Complete:** after deploying, Azure **deletes** resources in the resource group that are not in the template. Useful to keep a resource group exactly matching code, but dangerous: a resource created manually, or by another team's template in the same group, gets deleted.

Details a strong candidate knows:

- Complete mode works only at resource-group scope.
- Always run **what-if** first: `az deployment group what-if --mode Complete ...` shows what would be deleted.
- In incremental mode, a resource that *is* in the template has its properties fully reapplied: properties you leave out may be reset to defaults (for example, a missing setting on an App Service).
- Newer alternative: **deployment stacks**, which track managed resources and can delete or detach resources removed from the template, with deny settings to block manual changes.

</details>

### Q5. (M) Give a PowerShell or Bash script you wrote for operations work.

**Key points:** something real (agent cleanup, bulk permissions via REST or `az devops`, PAT expiry report); error handling (`set -euo pipefail`, `$ErrorActionPreference = 'Stop'`).

<details><summary>Detailed answer</summary>

Look for a real story with detail. Example of a good answer:

"We had pipelines failing with expired service connections. I wrote a PowerShell script, run nightly in a pipeline, that lists all service connections via the REST API, reads the secret expiry of each app registration with Microsoft Graph, and posts a Teams message for any expiring in 30 days."

```bash
#!/usr/bin/env bash
set -euo pipefail                       # stop on error, unset var, failed pipe
az devops configure --defaults organization=https://dev.azure.com/acme
for p in $(az devops project list --query "value[].name" -o tsv); do
  az pipelines list --project "$p" --query "[?queueStatus=='disabled'].name" -o tsv
done
```

What to probe:

- **Error handling:** `set -euo pipefail` in Bash; `$ErrorActionPreference = 'Stop'` and `try/catch` in PowerShell; checking exit codes of CLI calls (`$LASTEXITCODE`).
- **Auth:** uses `System.AccessToken` or a managed identity in pipelines, not a personal PAT pasted in the script.
- **Idempotency:** safe to run twice.
- **Logging and dry-run mode** for scripts that change things in bulk.
- Cross-platform: PowerShell 7 (`pwsh`) on Linux agents.

Red flag: "I mostly copy scripts from the internet" with no detail.

</details>

### Q6. (M) Compare Jenkins, GitHub Actions and GitLab CI with Azure Pipelines.

**Key points:** Jenkins = self-managed server + plugins; GitHub Actions = workflows + marketplace + runners; GitLab CI = `.gitlab-ci.yml` + runners. Same ideas everywhere.

<details><summary>Detailed answer</summary>

| Concept | Azure Pipelines | GitHub Actions | GitLab CI | Jenkins |
|---|---|---|---|---|
| Definition file | `azure-pipelines.yml` | `.github/workflows/*.yml` | `.gitlab-ci.yml` | `Jenkinsfile` (Groovy) |
| Unit of work | stage → job → step | workflow → job → step | stage → job → script | pipeline → stage → step |
| Compute | Agents (hosted/self-hosted) | Runners (hosted/self-hosted) | Runners (shared/specific) | Controller + agents |
| Reuse | Templates, `extends` | Reusable workflows, composite actions | `include`, `extends` | Shared libraries |
| Secrets | Variable groups, Key Vault | Secrets, environments, OIDC | CI/CD variables, OIDC | Credentials plugin |
| Approvals | Environments + checks | Environments + protection rules | Protected environments | Input step, plugins |
| Hosting | SaaS | SaaS | SaaS or self-managed | Self-managed only |

Opinions a lead should hold:

- **Jenkins:** very flexible, but the team owns the server, plugin upgrades, security patches and backups. Plugin sprawl is a common pain.
- **GitHub Actions:** best when code is on GitHub; huge marketplace, but third-party actions must be pinned to a commit SHA for security.
- **GitLab CI:** strong all-in-one (repo, CI, registry, security scans).
- **Azure Pipelines:** strongest when you also use Boards, Test Plans, Artifacts and need enterprise approvals and checks. Can build code from GitHub too.

</details>

### Q7. (T) A team is moving 50 Jenkins jobs to Azure Pipelines. How do you plan it?

**Key points:** inventory; group by pattern; shared templates first; low-risk first; run in parallel; switch off Jenkins; move credentials to Key Vault.

<details><summary>Detailed answer</summary>

**1. Discover (1–2 weeks)**

- Inventory all 50 jobs: type (freestyle/pipeline), triggers, plugins used, agents/labels, credentials, downstream jobs, schedules, who owns each.
- Find dead jobs (not run in 90 days) and retire them instead of migrating.

**2. Design**

- Group jobs by pattern (for example, "Java Maven service", "Node frontend", "DB migration") and build one **YAML template per pattern** in a central repo.
- Map concepts: Jenkins agents/labels → agent pools + demands; credentials → Key Vault + service connections; shared libraries → templates; upstream/downstream jobs → pipeline resource triggers.
- Plan replacements for plugins that have no direct equivalent.

**3. Migrate in waves**

- Pilot 2–3 low-risk jobs; fix the templates.
- Then waves of 10. Run **Jenkins and Azure Pipelines in parallel** for a few runs and compare artifacts/results.
- Switch triggers to Azure Pipelines, make Jenkins jobs read-only, then delete after a cool-off period.

**4. Close out**

- Rotate every credential that lived in Jenkins.
- Documentation and a short training for developers.
- Track progress on an Azure Boards epic with a work item per job.

Tools: Azure Pipelines doesn't import Jenkinsfiles directly, but GitHub Actions Importer can help with analysis; mostly it's a manual rewrite using templates.

</details>
