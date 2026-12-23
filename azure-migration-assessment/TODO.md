# To-do: SharePoint sheets for my assigned services

The team tracks the migration in three sheets on the **TeamEXTACTPASNMSFT** SharePoint site:

| Sheet | Tab | What goes in it |
|---|---|---|
| `BSP_API's_List.xlsx` | API_Mapping | One row per API (already assigned). Fill in Move Group, Remediation, Status and Gen AI. |
| `Downstream.xlsx` | Down Stream | One row per downstream dependency of each service. |
| `Remediation.xlsx` | Analysis | Only services that use **cloud-specific technology**: AWS S3, DynamoDB, KMS, CloudHSM, Redis, SMB and similar. List the current files and the files to change. |

Rows ready to paste are in `sharepoint-updates/<service>-sharepoint-rows.xlsx`, one tab per SharePoint sheet.

All unanswered questions are collected in **[OPEN-QUESTIONS.md](OPEN-QUESTIONS.md)**.

## 1. bspr-migrate-sync-mk1-dpa2 (due 14-dec-26): analysis done

- [ ] **BSP_API's_List, row 174:** paste from tab `1 BSP_API_List`.
  - First ask your lead what **Move Group** and **Gen AI** mean. Those two cells are marked "ASK LEAD".
- [ ] **Downstream:** paste the 9 rows from tab `2 Downstream` at the bottom.
  - S.No continues the sheet's numbering.
  - Check that the columns to the right of *Physical Environment* match before pasting.
- [ ] **Remediation, Analysis tab:** paste the AWS S3 row from tab `3 Remediation` as the next S.No.
- [ ] Ask the app team the questions in the `Open Questions` tab of `sheets/bspr-migrate-sync-mk1-dpa2.xlsx`. Most important:
  - Is this a one-time MK1 → DPA2 tool?
  - Which cron jobs are enabled per environment?
  - What database engine does MK1 use (MySQL?)
  - Is the storage real AWS S3?

## 2. Next services (dates from BSP_API's_List)

| # | Service | Due | Status |
|---|---|---|---|
| 175 | bspr-ordermanagement-notificatie | 15-dec-26 | Analysis done - paste rows from sharepoint-updates/ |
| 178 | bspr-smsbeheer | 16-dec-26 | Analysis done - paste rows from sharepoint-updates/ |
| 181 | bspr-voicebeheer | 17-dec-26 | Analysis done - paste rows from sharepoint-updates/ |
| 182 | bspr-current-account-closure | 17-dec-26 | Analysis done - paste rows from sharepoint-updates/ |
| 184 | bspr-eb-beheer | 18-dec-26 | Done |
| 185 | bspr-flanderijn | 18-dec-26 | Done |
| ? | bspr-ordermanagement-externe-betalingen-wl | - | Done (fill S.No from BSP_API's_List) |
| ? | bspc-zakelijk-financieringbeheer | - | Done (fill S.No from BSP_API's_List) |
| ? | bspx-mijn-klant-toegang-derden-beheer | - | Done (fill S.No from BSP_API's_List) |
| ? | bspx-betaalbatches | - | Done (fill S.No from BSP_API's_List) |
| ? | bspx-pega-cs-referencedata | - | Done (fill S.No from BSP_API's_List) |
| ? | bspx-mijn-incassobatches | - | Done (fill S.No from BSP_API's_List) |
| ? | bspx-pega-cs-payment-initiation | - | Done (fill S.No from BSP_API's_List) |

### What to send Claude for each service

Send screenshots, in this order:

1. `pom.xml`: the full file.
2. All `application*.yaml` / `.properties` files. `src/main/resources/application.yaml` matters most.
3. `compose.yml`, `Dockerfile` and `gitlab-ci-inputs.env`.
4. The fully expanded folder tree of `src/main/java`.
5. Classes for any of these, if present:
   - `@Scheduled` and `@KafkaListener`
   - S3, DynamoDB, KMS, CloudHSM, Redis, SMB, SFTP or file storage
   - `ApplicationConfig`
6. Anything the team already knows: callers, topics, environments.

For each service Claude returns:

- the filled 8-tab workbook in `sheets/`
- the paste-ready rows for all three SharePoint sheets in `sharepoint-updates/`

## Watch out for (from the team's Remediation sheet)

These technologies always need a row in Remediation.xlsx:

| Found in code | Azure target |
|---|---|
| AWS S3 SDK | Azure Blob Storage |
| DynamoDB | Azure Cosmos DB |
| AWS KMS | Azure Key Vault |
| AWS CloudHSM | Azure Key Vault Managed HSM / Azure Cloud HSM |
| Redis | Azure Managed Redis |
| SMB / jcifs / spring-integration-smb | Azure Files |
| Kafka / Axual | Azure Event Hubs |
