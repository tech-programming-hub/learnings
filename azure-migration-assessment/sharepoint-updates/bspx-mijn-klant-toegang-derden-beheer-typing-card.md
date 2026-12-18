# Typing card: bspx-mijn-klant-toegang-derden-beheer

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

Use **application-docker.yaml** as the bold label for every Down row.

## 1. BSP_API's_List (find the row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE: `No - config only (routes, Key Vault)` |
| Status | TYPE: `Completed` |

## 2. Downstream (9 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspx-mijn-klant-toegang-derden-beheer` (pom line 6), then Ctrl+D down 9 rows |
| Description | TYPE once: `PSD2 third-party permissions for MijnOmgeving` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | COPY the 7 client keys from `application-docker.yaml` lines 4, 8, 12, 16, 20, 24 and 26. Then TYPE `spring.security.oauth2.resourceserver.jwt` and `bspAuth` |
| Application | TYPE the matching `apic-...` name for each client row (see the workbook). Then TYPE `Auth0` and `Oauth` |
| End Point | COPY the `${..._HOST}/api` values from lines 5, 9, 13, 17, 21, 25 and 27. Then COPY `${OAUTH_SET_URI}` (line 47) and `${OAUTH_TOKEN_URI}` (line 52) |

## 3. Remediation.xlsx (Analysis)

Skip this sheet. There is no cloud-specific tech.

## 4. Template workbook (10 rows)

- **Row 1 (Up):** the MijnOmgeving callers.
- **Rows 2-8:** the 7 capabilities.
  - Port 443 via EGW.
  - The exception is `bsp-betaalinitiatie-bulk`: port 8538, called directly on the BSP cluster, with no API key.
- **Row 9:** Auth0 / JWT validation.
- **Row 10:** bspAuth OAuth.

**Do not copy any values from `application-local.yaml`.** It contains a real client-secret (line 16) and 6 X-Api-Keys (lines 47-69).
