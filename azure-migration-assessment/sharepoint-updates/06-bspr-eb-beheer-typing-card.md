# Typing card: bspr-eb-beheer

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

## Shortcuts

- **Repeated values:** in Excel, select the cell and the cells below it, then press **Ctrl+D** to copy it down.
- **The √ mark:** copy it from any existing row in the sheet.

## 1. BSP_API's_List, row 184

| Cell | Do |
|---|---|
| Remediation | TYPE: `Yes - Kafka to Event Hubs; Oracle decision` |
| Status | TYPE: `Completed` |

## 2. Downstream (3 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspr-eb-beheer` (pom line 6), then Ctrl+D down 3 rows |
| Description | TYPE once: `Fills EBDB from 8 Axual streams` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | COPY `EB_BEH_APP` (`application-docker.yaml` line 10). TYPE `bsp.core.event.axual` and `spring.kafka.properties.schema.registry` |
| Application | TYPE `Oracle`, `Kafka`, `Schema Registry` |
| End Point | COPY from `application-docker.yaml`: line 9 `${EB_DB_URL}`, line 13 `${BSP_KAFKA_BOOTSTRAP_SERVERS}`, line 17 `${BSP_SCHEMA_REGISTRY_URL}` |

## 3. Remediation.xlsx (Analysis)

Skip this sheet. There is no cloud-specific tech (no S3, DynamoDB, KMS, Redis or SMB).

## 4. Template workbook: Up and DownStream (12 rows)

| Rows | Microservice: COPY from | Application: TYPE |
|---|---|---|
| 1 (Up) | TYPE `SAS` | `SAS` |
| 2-9 (Up) | `application-docker.yaml` topic keys on lines 44, 48, 52, 56, 60, 64, 68, 72 | `Axual Kafka (consumes)`, then Ctrl+D down 8 rows |
| 10-12 (Down) | Same 3 rows as in step 2 | Same 3 rows as in step 2 |

Remediation tab: the same 12 rows. Each Remediation cell starts with the bold label **application-docker.yaml**, followed by the keys:

- **Rows 2-9 (topics):** `enabled`, `num-concurrent-threads`, `retry-enabled`
- **Row 10 (Oracle):** lines 4-11
- **Row 11 (Axual):** lines 12-23 and 28-31
- **Row 12 (Schema Registry):** line 17
