# Typing card: bspr-ordermanagement-externe-betalingen-wl

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

The bold label in the Remediation tab is **application-docker.yaml** for the Worldline and OAuth rows, and **application.yaml** for the SQL Server row.

## 1. BSP_API's_List (find the row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE: `Yes - SQL Server to Azure SQL (Liquibase)` |
| Status | TYPE: `Completed` |

## 2. Downstream (7 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspr-ordermanagement-externe-betalingen-wl` (pom line 5), then Ctrl+D down 7 rows |
| Description | TYPE once: `iDEAL/PIS via Worldline` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | COPY the client keys from `application-docker.yaml` lines 29, 31, 33, 35 and 37. Then TYPE `ordermgt_ext_betalingen_wl` and `bsp-auth` |
| Application | TYPE `Worldline`, then Ctrl+D down 5 rows. TYPE `SQL Server`, `Oauth` |
| End Point | COPY `${GATEWAY_WORLDLINE_URL}` (line 30), then Ctrl+D down 5 rows. For SQL Server, TYPE `SPRING_DATASOURCE_URL`. COPY `${BCA_TOKEN_URL}` (line 7) |

## 3. Remediation.xlsx (Analysis)

Add one row for SQL Server, the same as for smsbeheer. The text is in tab `3 Remediation` of the SharePoint rows file.

## 4. Template workbook: Up and DownStream (8 rows)

| Row | Microservice | Application | Port |
|---|---|---|---|
| 1 (Up) | TYPE `apir-ordermanagement-externe-betalingen-wl callers` | `Internal` | 8613 |
| 2-6 (Down) | 5 client keys (lines 29-37) | `Worldline` | 9443 |
| 7 (Down) | `ordermgt_ext_betalingen_wl` | `SQL Server` | 1433 |
| 8 (Down) | `bsp-auth` | `Oauth` | 8543 |

**Do not copy any values from `application-local.yml`.** Line 14 contains a real-looking client-secret.
