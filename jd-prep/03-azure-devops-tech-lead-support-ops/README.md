# Interview Kit — Technical Lead (Support & Operations), Azure DevOps

> **Interviewer kit** (HCLTech, panel TP1). You are taking this interview, not giving it. Use it to run a 45–55 minute round and record feedback per candidate.
> Questions marked **(M)** are moderate, **(T)** are tough. Each question has key points plus a detailed model answer; a candidate doesn't need every point.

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

## Question files

Each file has the questions with **key points** to listen for, and a collapsed **Detailed answer** (the full model answer, with YAML, config and commands where useful).

| # | File | Section | Time | Questions |
|---|---|---|---|---|
| 01 | [01-warm-up.md](01-warm-up.md) | Warm-up and experience | 0–5 min | 3 |
| 02 | [02-pipelines-agents.md](02-pipelines-agents.md) | Azure Pipelines and agents | 5–20 min | 9 |
| 03 | [03-boards-repos-artifacts-tests.md](03-boards-repos-artifacts-tests.md) | Boards, Repos, Artifacts, Test Plans | 20–28 min | 9 |
| 04 | [04-security-compliance.md](04-security-compliance.md) | Security and compliance | 28–33 min | 6 |
| 05 | [05-iac-scripting-ci-tools.md](05-iac-scripting-ci-tools.md) | Terraform, ARM/Bicep, scripting, Jenkins/GitHub/GitLab | 33–38 min | 7 |
| 06 | [06-azure-tough.md](06-azure-tough.md) | Tough bank: Azure (optional) | borrow time | 7 |
| 07 | [07-java-spring-boot-tough.md](07-java-spring-boot-tough.md) | Tough bank: Java and Spring Boot (optional) | borrow time | 7 |
| 08 | [08-kafka-microservices-tough.md](08-kafka-microservices-tough.md) | Tough bank: Kafka and microservices (optional) | borrow time | 9 |
| 09 | [09-scenarios.md](09-scenarios.md) | Scenario-based questions | 38–50 min | 8 |

## Red flags and closing (50–55 min) (50–55 min)

**Red flags**

- Only uses Classic pipelines and can't read YAML.
- Stores secrets as plain pipeline variables or in the repo.
- Has never set up a self-hosted agent or a service connection themselves.
- Debugs production while it's down instead of rolling back first.
- Can't name a single runbook or document they wrote, for a support and operations lead role.

**Closing questions**

- "What would you automate first in your first 30 days here?"
- "Do you have any questions for us?" (good candidates ask about team size, on-call, current tooling and pain points).
