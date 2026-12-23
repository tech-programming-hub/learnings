# Typing card: bspx-pega-cs-referencedata

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

Use **application-docker.yaml** as the bold label for the SQL Server row.

## 1. BSP_API's_List (find the row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE: `Yes - SQL Server to Azure SQL` |
| Status | TYPE: `Completed` |

## 2. Downstream (1 row)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspx-pega-cs-referencedata` (pom line 7) |
| Description | TYPE: `Reference data for Pega CS` |
| Down Stream | √ |
| Microservice Name (downstream) | COPY `bspx_pega_cs_referencedata_app` (`application-docker.yaml` line 4) |
| Application | TYPE `SQL Server` |
| End Point | COPY `${DATASOURCE_URL}` (line 3) |

## 3. Remediation.xlsx (Analysis)

Add one row for SQL Server, the same as for smsbeheer. The text is in tab `3 Remediation` of the SharePoint rows file.

## 4. Template workbook (2 rows)

- **Row 1 (Up):** `Pega CS`, through API management. It calls this service with a BCA token.
- **Row 2 (Down):** `bspx_pega_cs_referencedata_app`, SQL Server, port 1433. The TST host is kisdb-tst; the database is `snssfa`.

**Do not copy any values from `application-local.yaml`.** Line 22 contains the DB password.
