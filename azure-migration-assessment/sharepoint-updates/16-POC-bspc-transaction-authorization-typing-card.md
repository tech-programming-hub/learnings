# Typing card: bspc-transaction-authorization (POC)

Each cell is either **COPY** (copy it from IntelliJ inside the VDI) or **TYPE** (type the short text yourself).

## 1. BSP_API's_List (row for this service)

| Cell | Do |
|---|---|
| Remediation | TYPE `Yes - code: S3->Blob, KMS->Key Vault; MySQL->Azure MySQL` |
| Status | TYPE `Completed` |

## 2. Downstream (3 rows)

| Column | Do |
|---|---|
| Microservice Name | COPY `bspc-transaction-authorization` (pom line 7). Then Ctrl+D down 3 rows. |
| Description | TYPE once: `Transaction authorization, signed securelog (POC)` |
| Down Stream | √, then Ctrl+D down |
| Microservice Name (downstream) | TYPE `spring.datasource`, `aws.s3`, `aws.kms` |
| Application | TYPE `MySQL - txa`, `Amazon S3 - securelog bucket`, `AWS KMS - signing keys` |
| End Point | COPY from `application.yaml` lines 29, 42 and 52/55. |

## 3. Remediation.xlsx (Analysis): 3 rows

1. Amazon S3 securelog → Azure Blob. Files: `S3Util.java`, `S3Config.java`, `S3Properties.java` and `application.yaml` (aws.s3).
2. AWS KMS signing → Azure Key Vault keys. Files: `KmsUtil.java`, `KmsConfig.java`, `KmsProperties.java`, `AwsProperties.java` and `application.yaml` (aws.kms).
3. MySQL → Azure Database for MySQL. File: `application.yaml` (spring.datasource).

## 4. Template workbook (4 rows)

Up: signed-event senders. Down: MySQL, S3, KMS.

**Do not copy anything from `application-local.yaml`.** Lines 26-27 and 30-31 contain a REAL AWS IAM key pair. Report it so it can be rotated.
