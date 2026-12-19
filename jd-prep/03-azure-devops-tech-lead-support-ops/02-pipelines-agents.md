# 02 — Azure Pipelines and agents (5–20 min)

### Q1. (M) Classic release pipelines vs YAML multi-stage pipelines: which do you prefer and why?

**Key points:** YAML = in the repo, versioned, PR-reviewed, templates, environments. Classic = UI-driven, hard to review or reuse.

<details><summary>Detailed answer</summary>

YAML multi-stage pipelines are the default choice today:

- **Pipeline as code:** the `azure-pipelines.yml` lives in the same repo as the app, so a change to the pipeline goes through the same PR review and history as code. You can see who changed the deploy step and why.
- **Reuse:** templates (step, job, stage, `extends`) let 50 pipelines share one approved build-and-deploy pattern.
- **One file for CI and CD:** build, test and deploy stages in one definition, with environments, approvals and checks.
- **Branching:** a feature branch can change its pipeline without affecting `main`.

Classic pipelines are UI-based: changes are stored in Azure DevOps only, are hard to diff, can't be reviewed by PR and can't be templated well. Microsoft's new features land in YAML first, and new organisations can have Classic pipelines turned off.

A strong lead also mentions migration: "I export the Classic definition, rebuild it as YAML with templates, run both in parallel for a few releases, then disable the Classic one."

</details>

### Q2. (M) Explain the YAML hierarchy: stages, jobs, steps, tasks. What runs in parallel by default?

**Key points:** stage → jobs → steps (task or script); one job = one agent. Stages run in order; jobs in a stage run in parallel.

<details><summary>Detailed answer</summary>

- **Stage:** a logical phase (Build, Test, Deploy-Dev, Deploy-Prod). By default each stage depends on the previous one; `dependsOn: []` makes it start immediately, and `dependsOn` with a list makes fan-out/fan-in.
- **Job:** a unit of work that runs on **one agent**. Jobs in the same stage run **in parallel** by default, limited by free agents and parallel-job licences. Types: `job` (normal), `deployment` (tracked against an environment), and agentless `server` jobs (for example, a manual validation or a REST call).
- **Step:** the smallest unit inside a job, run in order on the same agent. A step is either a **task** (`DotNetCoreCLI@2`, `Maven@4`) or a **script** (`script`, `bash`, `pwsh`).

```yaml
stages:
- stage: Build
  jobs:
  - job: Api          # runs in parallel with Web
    steps:
    - task: Maven@4
  - job: Web
    steps:
    - script: npm ci && npm run build
- stage: DeployDev
  dependsOn: Build
  jobs:
  - deployment: Deploy
    environment: dev
```

Also good to hear: `strategy: matrix` for running one job across several OS/versions in parallel, and that files are not shared between jobs unless published as pipeline artifacts.

</details>

### Q3. (M) Microsoft-hosted vs self-hosted agents: when do you choose each?

**Key points:** hosted = no maintenance, clean VM, limits, no private network. Self-hosted = private network, custom tools, caches, but you patch and scale. Bonus: Managed DevOps Pools / VMSS agents.

<details><summary>Detailed answer</summary>

| | Microsoft-hosted | Self-hosted |
|---|---|---|
| Maintenance | None; Microsoft updates the image | You patch OS and tools |
| Clean state | Fresh VM every job | Workspace persists unless cleaned |
| Network | Public internet; can't reach private endpoints by default | Can sit in your VNet |
| Speed | Cold start, no cache between runs | Warm caches, faster for big builds |
| Limits | Job time limits, fixed VM size | Your hardware, your limits |
| Cost | Per parallel job | Per parallel job + your VMs |

Choose **hosted** for PR builds and standard builds with public dependencies. Choose **self-hosted** when you must deploy into private networks (private AKS, databases behind private endpoints), need special tools or licences, very large builds, or GPU.

Strong answer: "For self-hosted we use **Managed DevOps Pools** (or the older **VM Scale Set agent pools**), so Azure DevOps scales agents up and down and can give a fresh VM per job, which keeps the security benefit of hosted agents while sitting inside our VNet."

</details>

### Q4. (T) How do you set up and secure a self-hosted agent pool for 20 teams?

**Key points:** VMSS/Managed DevOps Pools or containers; separate prod and non-prod pools; pipeline permissions on pools; golden image; low-privilege service account; clean workspace.

<details><summary>Detailed answer</summary>

**Design**

- **Pools:** at least separate pools for non-prod and prod deployments. Prod agents sit in a locked-down subnet with network access only to prod resources. Optionally separate Linux and Windows pools.
- **Scaling:** Managed DevOps Pools or VMSS agent pools with min/max instances, so idle cost stays low and peaks are covered. Option "tear down after each use" gives clean agents.
- **Image:** a golden image built with Packer (often based on Microsoft's runner-images scripts), versioned and rebuilt monthly with OS patches and pinned tool versions.

**Security**

- Agents run as a **non-admin service account**; no interactive logins.
- **Registration:** the PAT or Entra identity is used only at configure time, with Agent Pools (read, manage) scope, then expires.
- **Pool permissions:** in project settings, the prod pool is not open to all pipelines; only approved pipelines are granted access, and the pool has checks (approvals) like an environment.
- **Workspace hygiene:** `workspace: clean: all` on jobs, or ephemeral agents, so one team's files or secrets don't leak into another team's job.
- **Network:** outbound only to required endpoints (Azure DevOps, package feeds, Azure resources); no inbound ports needed because agents poll Azure DevOps.

**Routing:** use **capabilities and demands** (`demands: java -equals 17`) so jobs land on agents with the right tools.

**Operations:** alerts on agent offline count and queue time; a runbook for the common failures (disk full, expired registration, agent update failure).

</details>

### Q5. (T) What are templates in YAML and how do you use `extends` templates for governance?

**Key points:** step/job/stage/variable templates remove duplication; `extends` forces every pipeline through an approved template; pair with the "Required template" check.

<details><summary>Detailed answer</summary>

**Include templates** insert reusable pieces:

```yaml
# in the app pipeline
resources:
  repositories:
  - repository: templates
    type: git
    name: Platform/pipeline-templates
    ref: refs/tags/v2.3        # pin a version

stages:
- template: stages/java-build.yml@templates
  parameters:
    javaVersion: '17'
```

**Extends templates** turn it around: the app pipeline can only fill in parameters of a central template, and the template decides what runs.

```yaml
extends:
  template: secure-pipeline.yml@templates
  parameters:
    buildSteps:
    - script: mvn -B verify
```

Inside `secure-pipeline.yml` the platform team always adds the security scan, SBOM and publish steps, and can even reject parameters that contain forbidden tasks (by looping over `parameters.buildSteps` and checking each step).

**Enforcement:** on the prod environment or service connection, add the **"Required template"** check. A pipeline that doesn't extend the approved template is blocked from deploying. That is how a lead turns "please use the template" into a rule.

Good extras: version templates with tags so a change doesn't break 50 pipelines at once; test template changes on a pilot pipeline first.

</details>

### Q6. (M) Difference between variables, variable groups, runtime parameters, and `$(var)`, `${{ }}`, `$[ ]` syntax?

**Key points:** `${{ }}` compile time; `$(var)` runtime macro before a task runs; `$[ ]` runtime expression for conditions and outputs. Parameters typed at queue time; variable groups shared and can link to Key Vault.

<details><summary>Detailed answer</summary>

**The three syntaxes**

| Syntax | When it's evaluated | Typical use |
|---|---|---|
| `${{ parameters.env }}` | Compile time, when YAML is expanded | Templates, `if`/`each` to add or remove stages and steps |
| `$(buildConfiguration)` | Runtime, just before a task runs | Values inside task inputs and scripts |
| `$[ variables.Build.SourceBranch ]` | Runtime, as an expression | `condition:`, reading output variables from earlier jobs |

Classic trap: a variable set by a script during the run can't be used in `${{ }}`, because compile time has already passed.

**Parameters vs variables**

- **Runtime parameters** are typed (`string`, `boolean`, `number`, `object`), can have allowed values, are chosen at queue time and can't change during the run. Good for "which environment" or "skip tests?".
- **Variables** are strings, can be changed during the run (`##vso[task.setvariable]`), can be secret.
- **Variable groups** (Library) share variables across pipelines; they can be **linked to Azure Key Vault** so secrets are pulled at runtime and never stored in Azure DevOps. They can also have approvals and pipeline permissions.

</details>

### Q7. (T) How do you pass a value from one job or stage to another?

**Key points:** output variable with `isOutput=true` in a named step; `dependencies.Job.outputs['step.var']` for jobs; `stageDependencies.Stage.Job.outputs['step.var']` for stages.

<details><summary>Detailed answer</summary>

Each job runs on its own agent, so normal variables don't travel. You need an **output variable**:

```yaml
stages:
- stage: Build
  jobs:
  - job: Version
    steps:
    - bash: echo "##vso[task.setvariable variable=appVersion;isOutput=true]1.4.2"
      name: setVer                      # step name is required

  - job: Package                        # same stage
    dependsOn: Version
    variables:
      ver: $[ dependencies.Version.outputs['setVer.appVersion'] ]
    steps:
    - script: echo $(ver)

- stage: Deploy                         # different stage
  dependsOn: Build
  variables:
    ver: $[ stageDependencies.Build.Version.outputs['setVer.appVersion'] ]
  jobs:
  - job: Show
    steps:
    - script: echo $(ver)
```

Points a strong candidate mentions:

- The step must have a `name`, and the setting must use `isOutput=true`.
- The consuming job/stage must have `dependsOn` the producer.
- For deployment jobs the path is different: it includes the deployment name and lifecycle hook (for example `outputs['Deploy.Deploy.setVer.appVersion']`).
- For files, not values, use `PublishPipelineArtifact` and `DownloadPipelineArtifact`.

</details>

### Q8. (T) A pipeline that took 8 minutes now takes 35. How do you investigate?

**Key points:** find the slow step in logs; separate queue time from run time; usual causes: no cache, agent shortage, big clone, unparallelised tests, slow artifact upload.

<details><summary>Detailed answer</summary>

**Step 1: where is the time going?**

- Compare a fast run and a slow run in the run summary: **queue time** (waiting for an agent) vs **execution time** per step.
- Queue time high → agent capacity: not enough parallel jobs, self-hosted pool at max, agents offline.
- One step slow → focus on that step.

**Step 2: common causes and fixes**

| Cause | Fix |
|---|---|
| Dependencies downloaded every run | `Cache@2` task keyed on lock file (`pom.xml`, `package-lock.json`) |
| Full git history cloned | `fetchDepth: 1` (shallow) and sparse checkout for monorepos |
| Tests run one by one | Split into parallel jobs or use test slicing; fix slow integration tests |
| Big artifacts | Publish only what deploy needs; use Pipeline Artifacts (faster than old Build Artifacts) |
| Hosted image changed / cold agent | Self-hosted agents with warm cache, or Managed DevOps Pools |
| Docker build without layer cache | Order Dockerfile layers well, use BuildKit cache |
| A new external call (scan, slow feed) | Check feed upstream latency; run scans in a parallel job |

**Step 3: prevent it.** Track pipeline duration over time (Analytics views or a dashboard) and alert when it grows by more than, say, 30%.

</details>

### Q9. (M) Deployment jobs and environments: what do they give you?

**Key points:** deployment history per environment, approvals and checks, strategies runOnce / rolling / canary.

<details><summary>Detailed answer</summary>

A **deployment job** targets an **environment** (for example `prod`), which gives you:

- **Traceability:** each environment shows which run, commit and work items were deployed, and when. Useful for audits.
- **Approvals and checks** on the environment: manual approval, branch control (only `main` may deploy), business hours, required template, Azure Monitor alert check (stop if prod is unhealthy), exclusive lock (one deployment at a time).
- **Deployment strategies** with lifecycle hooks (`preDeploy`, `deploy`, `routeTraffic`, `postRouteTraffic`, `on: failure/success`):

```yaml
- deployment: DeployApi
  environment: prod
  strategy:
    canary:
      increments: [10, 50]
      deploy:
        steps:
        - script: ./deploy.sh
      on:
        failure:
          steps:
          - script: ./rollback.sh
```

- **runOnce:** deploy everything at once (most common).
- **rolling:** for VM resources, update a few at a time.
- **canary:** send a small share of traffic to the new version first (works with Kubernetes resources).

Environments can also contain **resources** (Kubernetes namespaces, VMs) so deployment history is visible per resource.

</details>
