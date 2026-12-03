# Passwordless connection to Azure Database for PostgreSQL (Employee Management POC)

3 Dec 2026 · Anup Verma

## Summary and recommendation

Recommended for this POC: **Microsoft Entra authentication only** on Azure Database for PostgreSQL Flexible Server, the app's existing **user-assigned managed identity** as the database login, and **Spring Cloud Azure passwordless JDBC** (`spring.datasource.azure.passwordless-enabled=true`) in the app. No database password exists anywhere: not in Key Vault, not in Terraform, not in app settings.

- **What passwordless means here:** the app asks Microsoft Entra ID for a short-lived access token as its managed identity and sends that token where a password would go. PostgreSQL checks the token against the role mapped to that identity.
- **What changes in the code:** no Java code. One dependency (`spring-cloud-azure-starter-jdbc-postgresql`), three properties, and the PostgreSQL driver and Flyway module instead of MySQL's.
- **What changes in Azure:** the server gets `password_auth_enabled = false` and an Entra administrator. The app's identity gets a database role, either as an Entra administrator (POC) or as a least-privilege role (production).
- **Hosting:** the same app code works on App Service and Container Apps (managed identity) and on AKS (workload identity). Only how the identity reaches the app differs.

The POC today runs MySQL (`feature/azure`) and MongoDB (`feature/azure-nosql`). PostgreSQL is a third database variant, proposed in the last section; nothing has been changed yet.

## How it works

The app's managed identity gets an access token from Microsoft Entra ID and sends it as the password; PostgreSQL accepts it because the token's object ID maps to a database role.

```mermaid
sequenceDiagram
    participant App as Spring Boot app<br/>(user-assigned managed identity,<br/>Spring Cloud Azure passwordless JDBC)
    participant Entra as Microsoft Entra ID
    participant PG as PostgreSQL Flexible Server<br/>(Entra authentication only)
    App->>Entra: 1. Token request as the app's identity, scope oss-rdbms
    Entra-->>App: 2. Short-lived access token
    App->>PG: 3. Sign in: user = role name, password = token (TLS)
    PG->>PG: 4. Checks the token, maps its object ID to a database role
```

- **Token scope:** `https://ossrdbms-aad.database.windows.net/.default` (Azure CLI: `--resource-type oss-rdbms`), the same for every Azure Database for PostgreSQL server ([sign-in guide](https://learn.microsoft.com/azure/postgresql/flexible-server/how-to-configure-sign-in-azure-ad-authentication)).
- **Lifetime:** user tokens 5–60 minutes; system-assigned managed identity tokens up to 24 hours ([concepts](https://learn.microsoft.com/azure/postgresql/security/security-entra-concepts)). The plugin fetches a fresh one whenever the pool opens a connection.
- **What the server checks:** the token's signature and tenant, and the object ID behind it. The username must name the role mapped to that object ID.
- **Revoking access:** drop the role and access ends at once; deleting the identity alone ends it when its last token expires.

## All the ways, compared

Every passwordless way on PostgreSQL Flexible Server ends the same: an Entra access token is sent as the password. The choices are **who** the identity is and **how** the app gets the token. Flexible Server has only two authentication methods, PostgreSQL passwords and Microsoft Entra ID ([concepts](https://learn.microsoft.com/azure/postgresql/security/security-entra-concepts)), so certificate or Kerberos logins are not an option.

**How the app gets the token**

| Way | What you add | Token refresh | Fits this POC | Verdict |
| --- | --- | --- | --- | --- |
| A. [Spring Cloud Azure passwordless JDBC](https://learn.microsoft.com/azure/developer/java/spring-framework/postgresql-support) | `spring-cloud-azure-starter-jdbc-postgresql` + `spring.datasource.azure.passwordless-enabled=true` | Automatic: a new token for each new pooled connection | Yes: the POC already uses Spring Cloud Azure for Key Vault (`-Pazure`) | **Recommended** |
| B. [azure-identity-extensions plugin](https://learn.microsoft.com/java/api/overview/azure/identity-extensions-readme) without Spring Cloud Azure | `com.azure:azure-identity-extensions` + `authenticationPluginClassName=com.azure.identity.extensions.jdbc.postgresql.AzurePostgresqlAuthenticationPlugin` in the JDBC URL ([Java quickstart](https://learn.microsoft.com/azure/postgresql/flexible-server/connect-java)) | Automatic, same plugin as A | Yes, but A does the same with less configuration | Use for non-Spring tools: Liquibase, plain JDBC jobs |
| C. Own token code | `DefaultAzureCredential` → token for scope `https://ossrdbms-aad.database.windows.net/.default` → set as the pool's password | You write it: a token lives 5–60 minutes for users, up to 24 hours for managed identities | Possible, more code to own | Only when A and B cannot be used |
| D. [Service Connector](https://learn.microsoft.com/azure/service-connector/how-to-integrate-postgres) | `az webapp connection create postgres-flexible … --system-identity` (CLI extension `serviceconnector-passwordless`) | Same as A (it sets A's properties for Spring Boot) | Partly: it creates the role `aad_<connection>` and app settings outside Terraform | Good for a quick trial, not for this Terraform-built POC |

**Who the identity is**

| Identity | Where it works | Secret involved | Use in this POC |
| --- | --- | --- | --- |
| User-assigned managed identity | App Service, Container Apps, AKS (as workload identity), VMs | None | **Yes**: the app already has one for Key Vault |
| System-assigned managed identity | App Service, Container Apps, VMs | None | Possible, but it is recreated with the app, and the database role is matched by object ID, so the role breaks |
| AKS workload identity | AKS pods (Option 3), federated to a user-assigned identity | None | Yes, for Option 3 |
| Service principal with secret or certificate | Anywhere | A client secret or certificate to store and rotate | No: it moves the password, it does not remove it |
| Developer's own Entra account (`az login`) | A laptop or Cloud Shell | None | For looking at data and local tests against Azure |
| Entra group | Any member of the group | None | For people (admins, support), not for the app |

What stays not passwordless: the current way on `feature/azure` (MySQL password in Key Vault, read by the managed identity). It hides the password well, but the password still exists and can leak or expire.

## Azure side setup

Four things make the server accept the app's token: Entra authentication switched on, an Entra administrator, a database role for the app's identity, and outbound access to Entra ID. Terraform can do all four when the app's identity is itself an Entra administrator; a least-privilege role needs one SQL statement run inside the private network.

1. **Switch on Entra authentication, switch off passwords.** In `azurerm_postgresql_flexible_server`:

   ```hcl
   authentication {
     active_directory_auth_enabled = true
     password_auth_enabled         = false   # no administrator_login / password at all
     tenant_id                     = data.azurerm_client_config.current.tenant_id
   }
   ```

   Switching it on enables the `pgaadauth` extension and restarts the server ([concepts](https://learn.microsoft.com/azure/postgresql/security/security-entra-concepts)). Create the databases only after it is on (`depends_on`), so Entra roles can own them.
2. **Add Entra administrators** with `azurerm_postgresql_flexible_server_active_directory_administrator` (`object_id`, `principal_name`, `principal_type` = `User`, `Group` or `ServicePrincipal`; managed identities are `ServicePrincipal`). Several are allowed after the server exists. Only an Entra administrator can create the first Entra roles.
3. **Give the app's identity a database role.** Two ways:
   - **POC: make the app's user-assigned identity an Entra administrator** (one more resource of step 2). No SQL, all in Terraform. The app then has full rights, which equals today's MySQL setup, where the app signs in as `pocadmin` and Flyway changes the schema.
   - **Production: a least-privilege role.** An Entra administrator connects and runs `select * from pgaadauth_create_principal('<identity name>', false, false);`, then grants rights (`GRANT CONNECT`, schema `USAGE`/`CREATE`, table rights) ([manage Entra roles](https://learn.microsoft.com/azure/postgresql/flexible-server/how-to-manage-azure-ad-users)). The role name is the identity's display name; the role is matched by **object ID**, so a deleted and recreated identity with the same name does not get the old role back.
4. **Let the server and the app reach Entra ID.** Public access needs nothing extra. In a VNet with NSGs or route tables, allow outbound HTTPS to the service tag `AzureActiveDirectory`, and `login.microsoftonline.com` and `graph.microsoft.com` must resolve publicly ([network requirements](https://learn.microsoft.com/azure/postgresql/flexible-server/how-to-configure-sign-in-azure-ad-authentication)).

**The private-network constraint.** Our databases have public access disabled, and the GitHub runner or Cloud Shell cannot reach them. So the `pgaadauth_create_principal` step of the production way runs from the jumpbox (`db-access-on`), or from a deployment script inside the VNet. The POC way avoids that step entirely.

**People.** Add an Entra group (or your own account) as a second administrator for looking at data. From the jumpbox:

```bash
export PGPASSWORD=$(az account get-access-token --resource-type oss-rdbms --query accessToken -o tsv)   # an Entra token, not a password
psql "host=<server>.postgres.database.azure.com dbname=employee_poc user=<your Entra name or group> sslmode=require"
```

The token goes in `PGPASSWORD` because it is longer than psql accepts at its password prompt.

## Application side

The app needs one starter, three properties and the PostgreSQL driver; the Java code stays as it is. The POC already builds with Spring Boot 3.3.4 and Spring Cloud Azure 5.25.0 in the `azure` Maven profile, and passwordless JDBC exists since Spring Cloud Azure 4.5.0 ([support page](https://learn.microsoft.com/azure/developer/java/spring-framework/postgresql-support)).

**Dependencies** (`pom.xml`, profile `azure`, next to the Key Vault starter):

```xml
<dependency>
  <groupId>com.azure.spring</groupId>
  <artifactId>spring-cloud-azure-starter-jdbc-postgresql</artifactId>  <!-- the token plugin, wired into the DataSource -->
</dependency>
```

In every build: `org.postgresql:postgresql` (driver) instead of `mysql-connector-j`, and `flyway-database-postgresql` instead of `flyway-mysql` (Flyway 10 keeps each database in its own module).

**Properties** (`application-azure.properties`):

```properties
# TLS is mandatory on Azure
spring.datasource.url=jdbc:postgresql://${DB_HOST}:5432/employee_poc?sslmode=require
# the identity's database role name, e.g. emppocav-app-id
spring.datasource.username=${DB_USERNAME}
# an Entra token instead of a password
spring.datasource.azure.passwordless-enabled=true
# which user-assigned identity asks for the token
spring.datasource.azure.credential.managed-identity-enabled=true
spring.datasource.azure.credential.client-id=${AZURE_CLIENT_ID}
```

Comments sit on their own lines: in a `.properties` file a `#` after a value is part of the value.

No `spring.datasource.password` anywhere, and no Key Vault secret for the database.

**Flyway and the connection pool.** Spring Boot's Flyway uses the app's DataSource, so migrations sign in with the same token; no separate login. HikariCP opens connections through the plugin, which fetches a token for each new connection. PostgreSQL checks the password only when a connection opens, so a token that expires later does not drop open connections. Keep `max-lifetime` at its default (30 minutes) or lower.

**Per hosting option** (same properties everywhere):

| Option | How the identity reaches the app | Extra setup |
| --- | --- | --- |
| 1. Container Apps | User-assigned identity on the container app; `AZURE_CLIENT_ID` env var | None beyond the database role |
| 2. App Service | User-assigned identity on the web app and staging slot; `AZURE_CLIENT_ID` app setting | None beyond the database role (already set for Key Vault) |
| 3. AKS | Workload identity: a federated credential links the pod's service account to the user-assigned identity; the webhook injects `AZURE_CLIENT_ID` and a token file | Federated credential (already used for Key Vault on Option 3) |

**Local development.** On-prem and laptop runs keep their own database (H2 or a local PostgreSQL) without the `azure` profile; passwordless is an Azure concern. To test against the Azure database from a laptop: `az login`, a firewall rule or the jumpbox, and `managed-identity-enabled=false`, so the credential chain falls back to your Azure CLI sign-in.

## System-assigned identity instead?

It works with almost the same app configuration, but for this POC the user-assigned identity stays the recommendation: one identity for both slots, all three hosting options, and a role that survives a recreated app.

**What changes**

- **Properties:** keep `spring.datasource.azure.credential.managed-identity-enabled=true` and drop the `client-id` line, so the token comes from the app's own identity.
- **Terraform:** `identity { type = "SystemAssigned, UserAssigned" }` on the web app (the user-assigned one stays for Key Vault), and an Entra administrator with the web app's `principal_id` as `object_id` and the app's name as `principal_name`.
- **Database username:** the app's name, not the user-assigned identity's name.

**What it costs here**

| Issue | Why | Effect on this POC |
| --- | --- | --- |
| Staging slot has its own identity | Each slot gets its own system-assigned identity, and managed identities do not swap with the slot | Two roles (production, staging) and the username as a slot setting that stays with its slot; with user-assigned, both slots share one identity and one role |
| Not on AKS (Option 3) | Pods get identities through workload identity, which needs a user-assigned identity | App Service on system-assigned, AKS on user-assigned: two setups |
| Tied to the app's lifetime | A recreated app gets a new identity and object ID; roles are matched by object ID | The old role stops working; harmless with the nightly destroy (the database goes too), a problem where the database outlives the app |

**Test this first if you try it:** the app already has `AZURE_CLIENT_ID` set for Key Vault, and the Azure identity library reads that variable, so the database connection may silently use the user-assigned identity. Check which role signed in with `select current_user;` from the app's connection.

**When system-assigned fits better:** one app, no deployment slots, App Service or Container Apps only, and a database that lives exactly as long as the app. Then there is no separate identity to create, and Azure removes it with the app.

## Pitfalls and troubleshooting

Most failures come from a mismatch between the identity, its database role and the username the app sends.

| Symptom | Likely cause | Fix |
| --- | --- | --- |
| `password authentication failed for user "…"` | `spring.datasource.username` is not the role name mapped to the identity, or the role does not exist | Use the identity's display name as the username; check the role exists (`\du` as an Entra administrator) |
| Same error after the identity was deleted and recreated | Roles are matched by object ID, not by name ([concepts](https://learn.microsoft.com/azure/postgresql/security/security-entra-concepts)) | Keep the user-assigned identity outside the app's lifecycle; recreate the role for the new identity |
| The app picks the wrong identity, or `ManagedIdentityCredential authentication unavailable` | `client-id` missing or wrong, or the identity is not attached to the app (or to the staging slot) | Set `spring.datasource.azure.credential.client-id=${AZURE_CLIENT_ID}`; attach the identity to app and slot |
| Token requests time out from inside the VNet | Outbound traffic to Entra ID is blocked | Allow the `AzureActiveDirectory` service tag outbound ([network requirements](https://learn.microsoft.com/azure/postgresql/flexible-server/how-to-configure-sign-in-azure-ad-authentication)) |
| `Unable to load Authentication Plugin …AzurePostgresqlAuthenticationPlugin` | The plugin library is missing from the classpath of that tool (seen with the Liquibase CLI) | Add `azure-identity-extensions` to that tool's classpath, or let Spring Boot run the migration |
| Flyway: `Unsupported Database: PostgreSQL` | `flyway-database-postgresql` missing (Flyway 10) | Add the module |
| psql rejects the token at the password prompt | The token is longer than psql's prompt accepts | Pass it in `PGPASSWORD` |
| Entra administrator cannot be added, or `pgaadauth` functions are missing | Entra authentication not yet switched on (the switch restarts the server) | Apply `authentication { active_directory_auth_enabled = true }` first; create databases after it (`depends_on`) |
| An orphaned role stays after its identity was deleted | Flexible Server does not expose a way to drop the stale mapping by hand ([Q&A](https://learn.microsoft.com/en-us/answers/questions/5619319/remove-stale-principal-from-azure-postgresql-flexi)) | Avoid deleting identities that own roles; transfer ownership first. The linked Q&A lists the remaining options |

## Proposed changes to this repository (for discussion)

Proposal: a new branch **`feature/azure-postgres`**, cut from `feature/azure`, that swaps MySQL for passwordless PostgreSQL and keeps everything else (App Service, Redis, Event Hubs, Key Vault, GitHub Actions). Nothing is deleted from `feature/azure`, `feature/azure-nosql` or the local branches. Nothing has been changed yet.

| Area | Change on `feature/azure-postgres` |
| --- | --- |
| Maven | `postgresql` driver and `flyway-database-postgresql` instead of MySQL's; `spring-cloud-azure-starter-jdbc-postgresql` in the `azure` profile |
| Flyway scripts | V1–V4 rewritten in PostgreSQL syntax (identity columns, `timestamptz`, no MySQL-only types); same tables and seed data |
| Tests and CI | H2 in PostgreSQL mode for the fast tests; CI also runs against a real `postgres:16` service |
| `application-azure.properties` | The five passwordless properties; the `spring-datasource-password` Key Vault mapping removed |
| Terraform | `modules/mysql` → `modules/postgresql`: Flexible Server with `password_auth_enabled = false`, private access as today (delegated subnet, zone `privatelink.postgres.database.azure.com`); Entra administrators: the app's identity, the GitHub deploy identity and an optional people group (`TF_VAR_db_entra_admin_group_id`) |
| Secrets | No database password generated, stored or passed anywhere (`MYSQL_ADMIN_PASSWORD` and its Key Vault secret removed) |
| Scripts | Jumpbox gets `psql`; `db-access.sh` shows the token sign-in; `prepare-subscription.sh` checks PostgreSQL availability in the region; resource group and state key end in `-postgres` |
| GitHub Actions | Variant `postgres` on main's *Run workflow*; nightly destroy covers it |
| Docs | This doc as `docs/passwordless-postgresql.md`; README, deployment guide, on-prem-vs-azure (migration checklist row 1 and 11) and test plan updated |

**Test plan once built:**

1. `plan`, then `deploy` with variant `postgres`.
2. Sign in to the app and add an employee.
3. Prove no password exists: `az postgres flexible-server show --query authConfig` shows password authentication disabled, and the Key Vault holds no database secret.
4. Look at the data with `psql` and an Entra token from the jumpbox.
5. `destroy`.

**Phase 2 (production way, later):** replace "app identity as Entra administrator" with a least-privilege role created by `pgaadauth_create_principal` from a deployment script inside the VNet.

**Decisions for you:**

- [ ] Branch name `feature/azure-postgres`, cut from `feature/azure`
- [ ] POC way for the database role: the app's identity as an Entra administrator (no SQL step)
- [ ] PostgreSQL version 16

The same mechanism also works on the existing MySQL branch (Azure Database for MySQL supports Entra sign-in with `AzureMysqlAuthenticationPlugin`), if passwordless matters more than the database engine.

## Sources

- [Spring Cloud Azure: PostgreSQL support](https://learn.microsoft.com/azure/developer/java/spring-framework/postgresql-support) (Microsoft Learn)
- [Passwordless authentication with Spring Cloud Azure](https://learn.microsoft.com/azure/developer/java/spring-framework/passwordless-authentication) (Microsoft Learn)
- [Microsoft Entra authentication concepts for Azure Database for PostgreSQL](https://learn.microsoft.com/azure/postgresql/security/security-entra-concepts) (Microsoft Learn)
- [Use Microsoft Entra ID for authentication with Azure Database for PostgreSQL](https://learn.microsoft.com/azure/postgresql/flexible-server/how-to-configure-sign-in-azure-ad-authentication) (Microsoft Learn)
- [Manage Microsoft Entra roles in Azure Database for PostgreSQL](https://learn.microsoft.com/azure/postgresql/flexible-server/how-to-manage-azure-ad-users) (Microsoft Learn)
- [Quickstart: Java and JDBC with Azure Database for PostgreSQL](https://learn.microsoft.com/azure/postgresql/flexible-server/connect-java) (Microsoft Learn)
- [Azure identity extensions for Java](https://learn.microsoft.com/java/api/overview/azure/identity-extensions-readme) (Microsoft Learn)
- [Service Connector: Azure Database for PostgreSQL](https://learn.microsoft.com/azure/service-connector/how-to-integrate-postgres) (Microsoft Learn)
- [Flexible Server resource reference (activeDirectoryAuth, passwordAuth)](https://learn.microsoft.com/azure/templates/microsoft.dbforpostgresql/flexibleservers) (Microsoft Learn)
- [Terraform example with `active_directory_auth_enabled` and `password_auth_enabled = false`](https://github.com/hashicorp/terraform-provider-azurerm/issues/24736) (GitHub issue)
- [Removing a stale principal on Flexible Server](https://learn.microsoft.com/en-us/answers/questions/5619319/remove-stale-principal-from-azure-postgresql-flexi) (Microsoft Q&A)
