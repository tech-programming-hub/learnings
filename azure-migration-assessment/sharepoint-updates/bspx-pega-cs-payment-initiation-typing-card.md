# Typing card: bspx-pega-cs-payment-initiation

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

Use **application-docker.yaml** as the bold label for every Down row.

## 1. BSP_API's_List (find the row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE: `No - config only (routes, Key Vault)` |
| Status | TYPE: `Completed` |

## 2. Downstream (4 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspx-pega-cs-payment-initiation` (pom line 13), then Ctrl+D down 4 rows |
| Description | TYPE once: `Payment orders by advisors via Pega CS` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | COPY the client keys from `application-docker.yaml` lines 18, 22 and 26. Then TYPE `bspAuth` |
| Application | TYPE `apic-derdenbeheer`, `apic-internemedewerkerinzicht`, `WebSAS`, `Oauth` |
| End Point | COPY from lines 19, 23, 27 and 7 |

## 3. Remediation.xlsx (Analysis)

Skip this sheet. There is no cloud-specific tech.

## 4. Template workbook (5 rows)

- **Row 1 (Up):** Pega CS.
- **Rows 2-3:** derdenbeheer and internemedewerkerinzicht, through BSPGW on port 443.
- **Row 4:** WebSAS, port 8443, with mTLS using `PPI_KEYSTORE`.
- **Row 5:** bspAuth OAuth, port 8543.

**Do not copy any values from `application-local.yaml`.** Line 13 contains a real X-Api-Key, and line 32 a client-secret.
