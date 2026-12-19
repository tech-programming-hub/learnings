# 01 — Warm-up and experience (0–5 min)

### Q1. (M) Walk me through the Azure DevOps setup you last owned: how many projects, pipelines, agents and teams?

**Key points:** concrete numbers; what they configured themselves vs only used. Red flag: only ran pipelines someone else built.

<details><summary>Detailed answer</summary>

A strong candidate describes the setup like an owner, with numbers and decisions. For example:

"One Azure DevOps organisation, 4 projects, about 60 YAML pipelines for 8 teams. We had two self-hosted pools on VM Scale Sets (Linux for Java/Node builds, Windows for .NET), one for non-prod and one for prod deployments, plus Microsoft-hosted agents for PR validation. I set up the service connections using workload identity federation, the variable groups linked to Key Vault, the environments with approvals, and a shared template repo that every pipeline extends. Permissions came from Entra ID groups, not individual users."

What you are listening for:

- **Ownership words:** "I configured", "I designed", "I migrated", not "we used".
- **Admin areas:** organisation settings, agent pools, service connections, permissions, retention, billing/parallel jobs.
- **A reason for each choice:** why self-hosted, why separate prod pool.

Follow-up: "What would you change in that setup today?" A strong lead names a real weakness (for example, too many Classic pipelines left, secrets not yet moved to Key Vault).

</details>

### Q2. (M) What was the most painful production pipeline failure you supported, and what did you change afterwards?

**Key points:** clear timeline, root cause, fix, and a lasting change (runbook, alert, template, retry policy).

<details><summary>Detailed answer</summary>

Expect a STAR-style story with technical detail:

- **Situation:** "Release to production failed at 7 pm during a planned launch; 3 services were half deployed."
- **Action:** stopped further deployments, rolled back to the last good artifact, then found the cause (for example, a hosted agent image update changed the default Node version, or a service principal secret expired).
- **Result:** service restored in X minutes.
- **Lasting change:** pinned tool versions in the pipeline (`UseNode@1` with a fixed version), moved to workload identity federation so nothing expires, added a smoke test after deploy, wrote a runbook, and shared it in a blameless postmortem.

Red flags: blames another team, no root cause, nothing changed afterwards, or can't remember any detail (suggests they weren't hands-on).

</details>

### Q3. (M) As a Support & Operations lead, how do you split time between tickets, improvements and documentation?

**Key points:** triage by priority/SLA, protected time for automation that removes repeat tickets, runbooks updated after every incident.

<details><summary>Detailed answer</summary>

A good lead runs support as a system, not a queue:

- **Triage:** P1 (prod down, release blocked) handled immediately; P2/P3 by SLA. One person on rotation handles incoming tickets so the rest of the team can work on improvements.
- **Protected improvement time:** roughly 20–30% of capacity goes to removing the causes of the most frequent tickets (top 5 categories reviewed weekly or monthly).
- **Documentation as part of the work:** every incident ends with a runbook update; common fixes become self-service docs or wiki pages for developers.
- **Measures:** ticket volume per category, mean time to resolve, number of repeat tickets, pipeline success rate.

Follow-up: "Give an example of a ticket type you eliminated." Strong candidates have one (for example, "agent disk full" tickets removed by auto-cleanup of the workspace).

</details>
