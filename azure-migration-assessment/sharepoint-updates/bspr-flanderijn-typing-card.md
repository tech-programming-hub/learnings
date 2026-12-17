# Typing card: bspr-flanderijn

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

This service has **no `application-docker.yaml`**. All production config is in **`application.yml`**, so use that as the bold label.

## 1. BSP_API's_List, row 185

| Cell | Do |
|---|---|
| Remediation | TYPE: `No - config only (gateway routes, Key Vault)` |
| Status | TYPE: `Completed` |

## 2. Downstream (3 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspr-flanderijn` (pom line 6), then Ctrl+D down 3 rows |
| Description | TYPE once: `Flanderijn proxy: Pega dossiers to Flanderijn, events back to Pega` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | TYPE `bsp.core.client.connect`, `bsp.core.client.florijn-collections-api-event`, `pegaAuth` |
| Application | TYPE `Flanderijn`, `Pega Collections API`, `Oauth` |
| End Point | COPY from `application.yml`: line 25 `${FLANDERIJN_OUTBOUND_API_GATEWAY_URL}`, line 29 `${FLORIJN_OUTBOUND_API_GATEWAY_URL}`, line 16 `${PEGA_AUTH_URL}` |

## 3. Remediation.xlsx (Analysis)

Skip this sheet. There is no cloud-specific tech.

## 4. Template workbook: Up and DownStream (5 rows)

| Row | Microservice | Application |
|---|---|---|
| 1 (Up) | TYPE `Pega Collections` | `Pega` |
| 2 (Up) | TYPE `Flanderijn` | `Flanderijn (event callbacks)` |
| 3-5 (Down) | Same 3 rows as in step 2 | Same 3 rows as in step 2 |

**Ports:** 9443 for Flanderijn (apigw), 443 for both Pega rows (EGW).

## Remediation tab

The Remediation tab has the same 5 rows, each starting with the bold label **application.yml**:

- **Row 3 (Flanderijn):** lines 24-26, 38-43 and 45-49
- **Row 4 (Pega Collections API):** lines 28-36
- **Row 5 (OAuth):** lines 4-16

**Do not copy any values from `application-local.yml`.** Lines 8-9, 25, 29, 34 and 36 contain real secrets.
