# Typing card: bspr-ordermanagement-notificatie

Each cell says either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

## Shortcuts

- **File names:** in IntelliJ's Project view, right-click a file and choose Copy Path/Reference → File Name.
- **Repeated values:** in Excel, select the cell and the cells below it, then press **Ctrl+D** to copy it down.
- **The ✓ mark:** copy it from any existing row in the sheet.

## 1. BSP_API's_List, row 175

| Cell | Do |
|---|---|
| Remediation | TYPE: `Yes - Kafka to Event Hubs` |
| Status | TYPE: `Completed` |
| Move Group / Gen AI | Ask your lead |

## 2. Downstream (9 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspr-ordermanagement-notificatie` (pom line 5), then Ctrl+D down all 9 rows |
| Description | TYPE once: `Push/e-mail notification for rejected payments` |
| Down Stream | ✓, then Ctrl+D down |
| Microservice Name (downstream) | COPY the key names from `application-docker.yaml` lines 4, 9, 14, 19, 22, 27 |
| Application | TYPE `Internal` once, then Ctrl+D down 6 rows. For the last 3 rows, TYPE `Kafka`, `Schema Registry`, `Oauth` |
| End Point | COPY the `${...}` values from `application-docker.yaml` lines 5, 10, 15, 20, 23, 28, 46, 50, 67 |

## 3. Remediation.xlsx (Analysis)

Fill this only if your lead wants Kafka listed here.

| Cell | Do |
|---|---|
| Microservice | COPY the service name, then TYPE `Kafka` on the next line |
| Purpose | TYPE: `Consumes booking-result events from Kafka` |
| Current File | COPY these file names: `pom.xml`, `application-docker.yaml`, `application-local.yaml`, `BoekingsuitslagListener`, `BoekingsuitslagMapper`, `BSPOrdermanagementNotificatieConfig` |
| Files to be change | TYPE: `Change into Azure Event Hubs. Config only: application-docker.yaml, application-local.yaml` |
