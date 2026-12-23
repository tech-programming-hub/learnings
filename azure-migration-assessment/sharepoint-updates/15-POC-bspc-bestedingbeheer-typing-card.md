# Typing card: bspc-bestedingbeheer (POC 1)

Each cell is either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

## 1. BSP_API's_List (row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE `Yes - VM->AKS, SQL Server->Azure SQL, Redis->Azure Managed Redis` |
| Status | TYPE `Completed` |

## 2. Downstream (4 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspc-bestedingbeheer` (pom line 6). Then Ctrl+D down 4 rows. |
| Description | TYPE once: `Spending management capability (POC)` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | TYPE `spring.datasource`, `spring.data.redis`, `bspAuth`, `spring.security.oauth2.resourceserver.jwt` |
| Application | TYPE `SQL Server - spending DB`, `Redis (ShedLock lock store)`, `Oauth`, `Auth0 JWKS (TPGW)` |
| End Point | COPY from `application-docker.yaml` lines 17, 31 and 43. COPY the JWKS URL from `application.yaml` line 47. |

## 3. Remediation.xlsx (Analysis): 3 rows

1. Redis (ShedLock lock store) → Azure Managed Redis. Files: `application-docker.yaml` (spring.data.redis) and `xldeploy/.../application-otap.yaml` (redis).
2. SQL Server spending → Azure SQL. Files: `application-docker.yaml` (spring.datasource) and `liquibase/liquibase-*.properties`.
3. VM/systemd + XL Deploy → AKS. Files: `xldeploy/` (replace), plus new Helm/K8s manifests.

## 4. Template workbook (5 rows)

Up: internet channels. Down: SQL Server, Redis, bspAuth, Auth0 JWKS.

**Do not copy values from `application-t1.yaml`.** Lines 18, 24, 36 and 46 contain a real DB password, a client-secret and truststore passwords.
