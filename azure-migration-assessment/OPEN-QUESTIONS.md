# Open questions (to take up later)

Last updated: 18-dec-2026. Tick each question off when it is answered, and update the matching workbook.

## For the lead (all services)

- [ ] What do the **Move Group** and **Gen AI** columns in BSP_API's_List mean, and what goes in them?
- [ ] Convention for the **Microservice** column for external systems (KPN, CM, Pega, Flanderijn, databases): the YAML key, the real system name, or empty?

## Cross-cutting (platform / architecture)

- [ ] **Event Hubs authentication:** what replaces the Axual mTLS keystores? Workload Identity (OAuth) or a connection string?
- [ ] **Network from AKS:** is there a private route (ExpressRoute or VPN) to apigw (`apigw.*.bank.local:9443`) and EGW (`egw.*.bank.local`)? KPN, CM, Flanderijn and Pega are all reached through these.
- [ ] **Inbound callbacks:** who sets up the public ingress for callbacks (KPN, CM, Flanderijn), and who tells the external party the new URL?

## bspr-migrate-sync-mk1-dpa2 (174)

- [ ] Is this a one-time MK1 → DPA2 migration tool, or does it stay?
- [ ] Which of the 14 cron jobs are enabled in each environment?
- [ ] Which database engine does MK1 use (MySQL?), and where does it run?
- [ ] Is the storage real AWS S3, or something S3-compatible?
- [ ] Does `${DPA_API_*_URL}` include `/api`, or is it added through basePath? Check `application.yaml`.
- [ ] What is the exact key path of `tokens-allowed-maintain-*`? Search for "tokens-allowed".

## bspr-ordermanagement-notificatie (175)

- [ ] Producer of the `boekingsuitslag` topic: does it move to Event Hubs at the same time?
- [ ] `bspc-pushnotificatiebeheer` is hosted on AWS: where will it be after the migration?

## bspr-smsbeheer (178) and bspr-voicebeheer (181)

- [ ] Who calls `apir-smsbeheer` and `apir-voicebeheer`? Filter Downstream.xlsx column F on `smsbeheer` / `voicebeheer`.
- [ ] voicebeheer: get the ONT host and port values from `application-local.yaml`, the same way as for smsbeheer (via apigw?).
- [ ] Database: does BSP_SMSBEHEER / BSP_VOICEBEHEER move to Azure SQL, or stay on-prem SQL Server?

## bspr-current-account-closure (182)

- [ ] Can AKS reach WebSAS (on-prem)? Which firewall or route is needed?
- [ ] (Pilot) Where are the deploy manifests/Helm values and the production WebSAS keystore (JKS) stored today? Who provides AKS, ACR and Key Vault?
- [ ] A T1 client keystore (`src/test/resources/ca-closure-websas.verz-ota.local.jks`) is committed to Git. Check whether it contains a private key.

## bspr-eb-beheer (184)

- [ ] **Oracle EBDB:** keep it on-prem (via ExpressRoute), or move it to Oracle Database@Azure? (architect / lead)
- [ ] What is the real EBDB host and port? Local config points to a local container. (DBA)
- [ ] Axual runs on AWS today: when do the producers of the 8 topics move to Event Hubs? (platform team)

## bspr-flanderijn (185)

- [ ] How do Pega Cloud and Flanderijn reach this service today (which inbound gateway)? Both Up rows are marked "confirm".
- [ ] **Security:** `application-local.yml` lines 8-9, 25, 29, 34 and 36 contain real-looking secrets committed to Git. They need to be rotated and removed. Report this to the lead / security.

## bspr-ordermanagement-externe-betalingen-wl

- [ ] Who calls `apir-ordermanagement-externe-betalingen-wl`, and who calls the BackofficeMsm operations? Filter Downstream.xlsx.
- [ ] Where do the datasource URL, username and password come from in production? They are not in `application-docker.yaml`; probably `SPRING_DATASOURCE_*` environment variables.
- [ ] What is the SQL Server host and database name in production? Locally it is `ordermgt_ext_betalingen_wl_o`.
- [ ] Does the existing `bspr-ordermanagement-externe-betalingen-wl.xlsx` in the repo root already contain template data?
- [ ] Test dependencies use milestone versions (`4.1.0-M1`, pom lines 177 and 183). Tell the team.
- [ ] **Security:** `application-local.yml` line 14 contains a real-looking client-secret. It needs to be rotated and removed.

## bspc-zakelijk-financieringbeheer

- [ ] Who calls `apic-zakelijk-financieringbeheer`? Filter Downstream.xlsx.
- [ ] What is Quantum, and where does it run: on-prem, SaaS, or behind a gateway? There is no `application-local.yaml`, so no hosts are known.
- [ ] Does `application-docker.yaml` continue after line 38? Only lines 1-38 were seen.

## bspx-mijn-klant-toegang-derden-beheer

- [ ] Who calls `apix-mijn-klant-toegang-derden-beheer`? Is it the MijnOmgeving frontend or a BFF?
- [ ] `bsp-betaalinitiatie-bulk` is configured but has no client in the pom, and it is called directly on bsp-cluster6 rather than via EGW. Which adapter uses it (NotificationAdapter?), and does it stay direct after the move to AKS?
- [ ] `spring-boot-devtools` is on the runtime scope (pom lines 267-271). Remove it from the production image.
- [ ] **Security:** `application-local.yaml` contains a real-looking client-secret (line 16) and 6 X-Api-Keys (lines 47-69). They need to be rotated and removed.

## bspx-betaalbatches

- [ ] Who calls `apix-betaalbatches`? Is it the business banking frontend or a BFF?
- [ ] **Ingress limit:** on AKS, the ingress / Application Gateway must accept 15MB request bodies (pain.001 uploads, `max-http-form-post-size`). Who owns the ingress config?
- [ ] The docker profile has only a truststore. Locally a JKS client keystore is used. Is mTLS needed in production?
- [ ] **Security:** `application-local.yml` contains a real X-Api-Key (line 21) and a client-secret (line 35), even though Gitleaks is configured. Rotate them and check `.gitleaksignore`.

## bspx-pega-cs-referencedata

- [ ] Database `snssfa` (kisdb): who owns the schema and data (no Liquibase in this repo), and do other services use the same DB? That decides when it can move to Azure SQL.
- [ ] Logging writes to files (`file-appender.xml`, `logstash-appender.xml` -> `${LOG_FILE}`). On AKS: switch to stdout or mount a volume?
- [ ] How does Pega CS reach this API today: via API management `apim.np7.aws.local`? Will that move to Azure API Management?
- [ ] **Security:** `application-local.yaml` line 22 contains the TST DB password. It needs to be rotated and removed.

## bspx-mijn-incassobatches

- [ ] Who calls `apix-incassobatches`? Is it the business banking frontend?
- [ ] `apic-betaalinitiatie-incasso` is version 0.0.41 (pre-1.0). Is that API stable enough to move with?
- [ ] Do direct-debit files get uploaded (`PostIncassobestand`)? If so, check the ingress body size limit, as for betaalbatches (15MB).
- [ ] **Security:** `application-local.yml` line 10 contains a real client-secret. It needs to be rotated and removed.

## bspx-pega-cs-payment-initiation

- [ ] `PPI_KEYSTORE` is a WebSAS client certificate. What format is it (JKS or PKCS12)? Where is it stored today?
- [ ] Capabilities are called through BSPGW (`bspgw.*.bank.local`), not EGW. Is BSPGW reachable from AKS?
- [ ] Cleanup: the README is still the BSP template text, `application-local.yaml` uses client-id `bspx-pega-cs-contactbeeld` (copied from another service), and the pom execution id is `2`.
- [ ] **Security:** `application-local.yaml` line 13 contains a real X-Api-Key, and line 32 a client-secret. Both need to be rotated and removed.

## 15 POC bspc-bestedingbeheer
1. It runs on Linux VMs under systemd via XL Deploy (bsp-cluster6.verz.local), not Kubernetes. Is the Dockerfile / docker profile deployed anywhere today (OpenShift, a test cluster)? Which CD tool will deploy to AKS: Helm/GitOps or XL Deploy with an AKS target?
2. Redis: re-run the search `RedisTemplate|@Cacheable|CacheManager` with the regex toggle ON (the earlier search had a typo and regex off). Expected: no hits, so Redis is used for ShedLock only.
3. OAuth client (clientId bestedingbeheer, bspAuth) has no REST client in the code. Search `RestClient|WebClient|RestTemplate|OAuth2AuthorizedClient`: is it used or a leftover?
4. Who calls apic-bestedingbeheer (audience urn:asnbank:internet)? Which gateway route is used today?
5. JWT issuer-uri/jwk-set-uri are hard-coded to TST in every environment (application.yaml 46-47). What are the ACC/PROD values?
6. The OTAP profile overrides only the main scheduler; the daily-debited job runs with defaults (enabled, every minute). The docker profile drives both jobs from the same SPENDING_SCHEDULER_* vars. Intended?
7. OTAP Redis has no username/password/TLS; the docker profile has them. What is the on-prem Redis setup?
8. Committed secrets in application-t1.yaml (DB password, client-secret, truststore password): rotate them.
9. Liquibase BEBA-2924 changesets (2026) have no generated update/rollback scripts in scripts/generated.

## 16 POC bspc-transaction-authorization
1. URGENT: application-local.yaml lines 26-27 and 30-31 contain a real AWS IAM access key and secret (S3 + KMS). Deactivate and rotate it in AWS IAM, and report to security.
2. Signature format: AWS KMS ECDSA returns ASN.1 DER; Azure Key Vault ES256 returns raw R||S. Who verifies these signatures (auditors, other services)? Convert to DER to stay compatible?
3. Key ceremony: new Key Vault keys mean new public keys. How are they distributed? Keep the old AWS public keys to verify historic signatures?
4. Historic securelog objects in S3 (txa-s3-<env>): migrate to Blob (AzCopy) or keep S3 read-only for the retention period? Does the bucket use Object Lock? If so, use a Blob immutability policy.
5. key-version config (REG_SIGN_KEY_VERSION, SECURELOG_SIGN_KEY_VERSION) is not used by KmsUtil. Is it used in AuthorizationEventSigningService or the output?
6. Azure region for data residency (today eu-central-1 Frankfurt)?
7. Who calls the API and sends JWS-signed payloads (senders like 'test-adapter')? Which gateway route?
8. Only liquibase-local/tst properties are in the repo. Where are the ACC/PROD Liquibase settings?
9. shedlock-spring 5.15.0 vs shedlock-provider-jdbc-template 6.3.0: version mismatch.
