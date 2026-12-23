# Azure migration assessment

This folder holds migration assessment sheets for Java services moving from Kubernetes to Azure.

## Target platform

| Today | Azure |
|---|---|
| Kubernetes | Azure Kubernetes Service (AKS) |
| Kafka / Axual | Azure Event Hubs |
| Secrets | Azure Key Vault |

> **Confidential:** these sheets contain client service names, hostnames and configuration keys. Keep this repository private. Secret values are never written into the sheets.

## Layout

| Path | What it holds |
|---|---|
| `TODO.md` | What to fill in on the team's SharePoint sheets, and the next services |
| `sheets/` | One workbook per service |
| `sharepoint-updates/` | Rows ready to paste into BSP_API's_List, Downstream and Remediation |
| `tool/` | `migration-assessor`, a JDK-only Java tool that fills the template automatically from source code (see `tool/README.md`) |

## What each workbook contains

- **The template's original tabs:** Description, Technologies, Details, Up and DownStream, Remediation.
- **Added tabs:**
  - Runtime & AKS
  - Azure Mapping
  - Open Questions

## Services assessed

| Service | Method | Status |
|---|---|---|
| bspr-migrate-sync-mk1-dpa2 | Manual (screenshots of code/config) | Done; open questions pending |
| bspr-ordermanagement-notificatie | Manual (screenshots of code/config) | Done; open questions pending |
| bspr-smsbeheer | Manual (screenshots of code/config) | Done; open questions pending |
| bspr-voicebeheer | Manual (screenshots of code/config) | Done; open questions pending |
| bspr-current-account-closure | Manual (screenshots of code/config) | Done |
| bspr-eb-beheer | Manual (screenshots of code/config) | Done; Oracle hosting decision pending |
| bspr-flanderijn | Manual (screenshots of code/config) | Done; secrets in application-local.yml to rotate |
| bspr-ordermanagement-externe-betalingen-wl | Manual (screenshots of code/config) | Done; callers + DB host to confirm |
| bspc-zakelijk-financieringbeheer | Manual (screenshots of code/config) | Done; callers + Quantum location to confirm |
| bspx-mijn-klant-toegang-derden-beheer | Manual (screenshots of code/config) | Done; secrets in application-local.yaml to rotate |
| bspx-betaalbatches | Manual (screenshots of code/config) | Done; 15MB ingress limit; secrets in application-local.yml to rotate |
| bspx-pega-cs-referencedata | Manual (screenshots of code/config) | Done; SQL Server to Azure SQL; file logging to stdout |
| bspx-mijn-incassobatches | Manual (screenshots of code/config) | Done; config only; client-secret in application-local.yml to rotate |
| bspx-pega-cs-payment-initiation | Manual (screenshots of code/config) | Done; config only; WebSAS route; secrets in application-local.yaml to rotate |

## Adding a service

1. Put the new workbook at `sheets/<service-name>.xlsx`.
2. Add a row for it to the table above.


Files in `sheets/` and `sharepoint-updates/` are prefixed with the service number (01-14), matching the numbering of the IntelliJ projects.
