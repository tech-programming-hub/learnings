# 03 — Boards, Repos, Artifacts, Test Plans (20–28 min)

```mermaid
flowchart LR
    WI["Boards<br/>work item AB#123"] --> PR["Repos<br/>branch + PR<br/>policies"]
    PR --> CI["Pipelines<br/>build + tests"]
    CI --> PKG["Artifacts<br/>feed @local →<br/>@prerelease → @release"]
    PKG --> CD["Pipelines<br/>deploy to<br/>environments"]
    CD -->|status + links| WI
    CI --> TP["Test Plans<br/>results linked<br/>to requirements"]
```

### Q1. (M) How do you set up Azure Boards for a new Scrum team?

**Key points:** process (Agile, Scrum, CMMI, Basic) or inherited process; area paths per team; iteration paths per sprint; capacity; backlog levels.

<details><summary>Detailed answer</summary>

1. **Process:** choose Scrum (Epic → Feature → Product Backlog Item → Task) or Agile (Epic → Feature → User Story → Task). If the company needs custom fields, use an **inherited process** from the start.
2. **Team:** create the team in project settings; it gets its own backlog and board.
3. **Area paths:** one area per team (for example `Project\Payments`). The team's backlog shows only work items in its area, which keeps boards clean when several teams share a project.
4. **Iteration paths:** create sprints with dates (`Project\2027\Sprint 01`), and select them for the team.
5. **Capacity:** set each member's capacity per day and days off, so the sprint burndown and capacity bars are realistic.
6. **Board setup:** columns that match the real workflow (for example, New → Active → In Review → Testing → Done), split columns for Doing/Done, WIP limits, swimlanes for expedite work, card fields and styling rules (for example, red card if blocked).
7. **Queries and dashboards:** sprint burndown, velocity, cumulative flow, and a "bugs older than 30 days" query.

A strong candidate also mentions team settings like "bugs on backlog as requirements or as tasks" and working days.

</details>

### Q2. (T) A client wants a custom field and a new work item state. How do you do it without breaking other projects?

**Key points:** system processes can't be edited; create an inherited process, change it, move only that project to it.

<details><summary>Detailed answer</summary>

- The four **system processes** (Basic, Agile, Scrum, CMMI) are locked.
- In **Organization settings → Boards → Process**, create an **inherited process** (for example "Scrum - ClientX") from Scrum.
- In it, add the custom field (for example "Customer Impact", a picklist) to the work item type, add the new state (for example "Ready for UAT") in the right state category (Proposed / In Progress / Resolved / Completed), and add rules (for example, make the field required when state = Ready for UAT).
- **Change only that project's process** to the inherited one. Other projects keep their process, so nothing breaks.

Things to watch:

- State category matters: it controls how the board and burndown treat the state.
- Board columns need to be mapped to the new state.
- Queries, dashboards and pipelines that filter on state names may need updating.
- Old on-prem **XML process** (hosted XML) is different; a strong candidate may mention migrating from it.

</details>

### Q3. (M) How do you link Boards, Repos and Pipelines end to end?

**Key points:** branch policy requiring linked work items; `AB#123` in commits/PRs (also from GitHub); work items shown per run; deployment status on work items.

<details><summary>Detailed answer</summary>

**Boards → Repos**

- Create the branch from the work item (Development section), so it is linked from the start.
- Mention `#123` (Azure Repos) or `AB#123` (GitHub) in commit messages or PR descriptions to link.
- Branch policy **"Check for linked work items"** makes linking mandatory on PRs to `main`.
- Optional: "complete linked work items after merging", to close items automatically.

**Repos → Pipelines**

- The run summary shows the commits and work items included in the run.
- Setting in the pipeline's options: automatically link work items included in this run, and optionally create a bug work item when the build fails.

**Pipelines → Boards**

- Deployment status appears on the work item's **Deployment** control: which environment it reached (dev, test, prod).
- With environments, you can see exactly which work items were in each production deployment, which helps release notes and audits.

**Dashboards** combine it: velocity, pipeline success rate, test pass rate, deployment frequency.

</details>

### Q4. (M) Which branch policies do you put on `main`?

**Key points:** minimum reviewers, linked work items, comment resolution, build validation, status checks, merge type limits; no direct pushes.

<details><summary>Detailed answer</summary>

On `main` (and release branches), a strong lead sets:

- **Require a minimum number of reviewers** (usually 2 for prod code), with "reset votes on new pushes" and "requestors can't approve their own changes".
- **Check for linked work items:** required.
- **Check for comment resolution:** required, so review comments aren't ignored.
- **Limit merge types:** usually squash merge for a clean history.
- **Build validation:** a PR pipeline (compile, unit tests, lint, SAST) must pass; set an expiry so a stale result must re-run after `main` changes.
- **Status checks:** from external tools (SonarQube quality gate, security scan).
- **Automatically included reviewers:** code owners for sensitive folders (for example, the platform team for `/pipelines` or `/infra`).

And on the repo security side: deny "Bypass policies" and "Force push" for normal users; only a small admin group can bypass, and that is audited.

</details>

### Q5. (M) What is an Azure Artifacts feed, and what are upstream sources?

**Key points:** private package repo (NuGet, npm, Maven, Python, Universal); upstreams proxy public registries and save a copy.

<details><summary>Detailed answer</summary>

An **Azure Artifacts feed** is a private package repository. One feed can hold several package types: NuGet, npm, Maven, Gradle, Python (pip/twine), Cargo and Universal Packages (any files).

- **Scope:** organisation-scoped or project-scoped feeds; permissions per feed (Reader, Collaborator, Contributor, Owner).
- **Publishing:** pipelines publish internal libraries (`mvn deploy`, `npm publish`, `NuGetCommand push`).

**Upstream sources** let the feed act as a proxy for public registries (npmjs.com, nuget.org, Maven Central, PyPI) and for other internal feeds:

- Developers and pipelines point to **one** feed URL only.
- The first time a public package is requested, the feed downloads it and **saves a copy**. If the public package is later deleted or the public registry is down, builds still work.
- You get a record of every external package in use, useful for security and licence review.
- Upstream packages are cached in the feed's storage.

Retention policies control how many versions are kept, so storage cost doesn't grow forever.

</details>

### Q6. (T) Explain feed views (@local, @prerelease, @release) and how you promote packages.

**Key points:** every package lands in @local; promote tested versions to @prerelease then @release; consumers point to @release.

<details><summary>Detailed answer</summary>

**Views** are filtered subsets of a feed:

- **@local:** every package version published to the feed, plus packages saved from upstreams. This is the default view.
- **@prerelease** and **@release:** contain only versions that someone (or a pipeline) has **promoted**.

Flow:

1. CI builds `my-lib 2.3.0` and publishes it to the feed → it's in @local.
2. Integration tests pass → pipeline promotes it to @prerelease (REST API or the UI "Promote" button).
3. After sign-off, promote to @release.
4. Consumer teams use the feed URL with `@release` (for example `.../myfeed@release/...`), so they only receive approved versions.

Why it matters: a broken library version never reaches other teams just because it was published. It also lets you share a feed view with another project or organisation while keeping work-in-progress private.

Note: a package version is immutable; you can't re-publish `2.3.0` with different content, even after deleting it. Teams must bump the version.

</details>

### Q7. (T) How do you prevent dependency confusion attacks with Artifacts?

**Key points:** single feed with upstreams instead of multiple sources in client config; reserve internal names; upstream behaviour controls; lock files.

<details><summary>Detailed answer</summary>

**The attack:** an attacker publishes a public package with the same name as your internal package (for example `acme-auth-utils`) but a higher version. If a client is configured with both the public registry and your private feed, it may pick the public, malicious one.

**Defences:**

- **One source only:** `.npmrc`, `nuget.config`, `settings.xml`, `pip.conf` point only to your Azure Artifacts feed. Public packages come through **upstream sources**, never directly. (In NuGet, `<clear/>` removes nuget.org.)
- **Upstream behaviour:** Azure Artifacts blocks public versions of a package when the same package name already exists in your feed as internal (published) versions; don't turn that protection off without a reason.
- **Reserve names:** publish placeholder versions of internal package names, or use **scopes/prefixes** (`@acme/` npm scope, NuGet ID prefix reservation on nuget.org).
- **Lock files:** `package-lock.json`, `packages.lock.json` with integrity hashes; use `npm ci` in pipelines.
- **Scanning:** dependency scanning in PR builds to catch unexpected new packages.

</details>

### Q8. (M) How do you run automated tests in a pipeline and publish results?

**Key points:** run tests in the build; `PublishTestResults@2` (JUnit/TRX) and code coverage; fail on failures; Tests tab, flaky-test detection.

<details><summary>Detailed answer</summary>

```yaml
- task: Maven@4
  inputs:
    goals: 'verify'
    publishJUnitResults: true
    testResultsFiles: '**/surefire-reports/TEST-*.xml'

- task: PublishTestResults@2        # for tools without built-in publishing
  condition: succeededOrFailed()    # publish even if tests failed
  inputs:
    testResultsFormat: 'JUnit'
    testResultsFiles: '**/junit*.xml'
    failTaskOnFailedTests: true

- task: PublishCodeCoverageResults@2
  inputs:
    summaryFileLocation: '**/jacoco.xml'
```

Points a strong candidate mentions:

- `condition: succeededOrFailed()` so failing results are still published and visible.
- The **Tests** tab shows pass/fail per test, history, and duration; **Analytics** shows test trends and the slowest tests.
- **Flaky test** detection can mark tests that pass and fail on the same code; flaky tests can be excluded from failing the build while being fixed.
- **Test environments:** spin up dependencies with containers (`services:` in the job, Testcontainers) or a dedicated test environment created by IaC and torn down after the run.
- Test pyramid: unit tests on every PR, integration on merge, UI/end-to-end nightly or before prod.

</details>

### Q9. (M) What do Azure Test Plans give you that pipeline tests don't?

**Key points:** manual and exploratory testing; test plans/suites tied to requirements; traceability; link automated tests to test cases.

<details><summary>Detailed answer</summary>

Pipeline tests are automated and run on every build. **Azure Test Plans** covers what automation doesn't:

- **Manual testing:** test plans → test suites → test cases with steps and expected results. Testers run them in the web runner and mark each step pass/fail, with screenshots and bugs created in one click.
- **Requirement-based suites:** a suite linked to a user story shows which requirements are tested and their pass rate, so a PO can see "is this feature ready?".
- **Exploratory testing:** the Test & Feedback browser extension records screenshots, notes and actions while exploring and files bugs with that context.
- **UAT:** business users run tests without needing code access.
- **Traceability:** requirement → test case → test result → bug, all linked.
- **Automated test association:** an automated test (for example, a JUnit/MSTest method) can be associated with a test case and run from a test plan in a release, combining manual and automated results.

Note: Test Plans needs the Basic + Test Plans access level (a paid licence), so a lead should know who actually needs it.

</details>
