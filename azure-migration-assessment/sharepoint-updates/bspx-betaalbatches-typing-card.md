# Typing card: bspx-betaalbatches

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

Use **application-docker.yaml** as the bold label for every Down row. The Up row uses **application.yml** (the 15MB upload limit).

## 1. BSP_API's_List (find the row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE: `No - config only (routes, 15MB ingress, Key Vault)` |
| Status | TYPE: `Completed` |

## 2. Downstream (8 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspx-betaalbatches` (pom line 6), then Ctrl+D down 8 rows |
| Description | TYPE once: `Approve and execute business payment batches` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | COPY the 7 client keys from `application-docker.yaml` lines 4, 8, 14, 18, 22, 26 and 30. Then TYPE `bspAuth` |
| Application | TYPE the matching `apic-...` name for each row (see the workbook). Then TYPE `Oauth` |
| End Point | COPY the `${..._URL}` values from lines 5, 9, 15, 19, 23, 27 and 31. Then COPY `${BCA_TOKEN_URL}` (line 48) |

## 3. Remediation.xlsx (Analysis)

Skip this sheet. There is no cloud-specific tech.

## 4. Template workbook (9 rows)

- **Row 1 (Up):** the business customer channel. Port 8608, uploads up to 15MB.
- **Rows 2-8:** the 7 capabilities. Where each one is reached (from `application-local.yml`):
  - fido and authenticatie: LSM, port 9443
  - bulk (8538), autorisatie (8473) and rekeninginzicht (8453): directly on bsp-cluster6
  - klantbeheer and counterparty-administration: EGW, port 443
- **Row 9:** bspAuth OAuth, port 8543.

**Do not copy any values from `application-local.yml`.** It contains a real X-Api-Key (line 21) and a client-secret (line 35).
