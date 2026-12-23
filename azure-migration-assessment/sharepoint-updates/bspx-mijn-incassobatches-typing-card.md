# Typing card: bspx-mijn-incassobatches

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

Use **application-docker.yml** as the bold label for every Down row.

## 1. BSP_API's_List (find the row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE: `No - config only (routes, Key Vault)` |
| Status | TYPE: `Completed` |

## 2. Downstream (5 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspx-mijn-incassobatches` (pom line 4), then Ctrl+D down 5 rows |
| Description | TYPE once: `Sign and send SEPA direct-debit batches` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | COPY the client keys from `application-docker.yml` lines 14, 18, 20 and 24. Then TYPE `bsp-auth` |
| Application | TYPE `apic-betaalinitiatie-incasso`, `apic-authenticatiebeheer`, `apic-authenticatie-historie`, `apic-klantbeheer`, `Oauth` |
| End Point | COPY from lines 15, 19, 21, 25 and 7 |

## 3. Remediation.xlsx (Analysis)

Skip this sheet. There is no cloud-specific tech.

## 4. Template workbook (6 rows)

- **Row 1 (Up):** the business customer channel.
- **Rows 2-5:** the 4 capabilities. Each one is reached through EGW on port 443, except `bsp-authenticatie`, which goes through LSM on port 9443.
- **Row 6:** bsp-auth OAuth, port 8543.

**Do not copy any values from `application-local.yml`.** Line 10 contains a real client-secret.
