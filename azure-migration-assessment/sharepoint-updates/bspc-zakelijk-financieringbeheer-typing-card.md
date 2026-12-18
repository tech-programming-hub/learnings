# Typing card: bspc-zakelijk-financieringbeheer

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

Use **application-docker.yaml** as the bold label for every Down row.

## 1. BSP_API's_List (find the row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE: `No - config only (network routes, Key Vault)` |
| Status | TYPE: `Completed` |

## 2. Downstream (3 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspc-zakelijk-financieringbeheer` (pom line 6), then Ctrl+D down 3 rows |
| Description | TYPE once: `Business financing capability: WebSAS + Quantum` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | TYPE `websas`, `web`, `bspAuth` |
| Application | TYPE `WebSAS`, `Quantum`, `Oauth` |
| End Point | COPY from `application-docker.yaml`: line 20 `${ZF_WEBSAS_BASEPATH}`, line 22 `${ZF_QUANTUM_BASEPATH}`, line 14 `${BCA_TOKEN_URL}` |

## 3. Remediation.xlsx (Analysis)

Skip this sheet. There is no cloud-specific tech.

## 4. Template workbook (4 rows)

| Row | Microservice | Application | Remediation keys (application-docker.yaml) |
|---|---|---|---|
| 1 (Up) | TYPE `apic-zakelijk-financieringbeheer callers` | `Internal` | caller changes its base URL |
| 2 (Down) | `websas` | `WebSAS` | lines 19-20, 26-33, 34-37 |
| 3 (Down) | `web` | `Quantum` | lines 21-25 |
| 4 (Down) | `bspAuth` | `Oauth` | lines 5-14 |
