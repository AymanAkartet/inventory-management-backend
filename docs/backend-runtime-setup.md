# Backend Runtime Setup — Secure Local Configuration

This document describes how to configure the Spring Boot backend locally and
safely for integration testing. It documents configuration requirements only; it
does not authorize database migrations, grants, backups, service startup, or
credential changes.

## 1. Configuration model

The backend reads runtime settings from Spring property placeholders in
`src/main/resources/application.properties`. At launch, Spring Boot resolves
those placeholders from the process or launch environment (for example, OS
environment variables, an approved secret manager, or the IDE Run Configuration
environment).

`.env.example` is only a template that lists variable names and placeholder
structure. **Spring Boot does not automatically load `.env` files in this
project**, and no dotenv loader or `spring.config.import` configuration is
present. Copying `.env.example` to `.env` will therefore not supply the required
values by itself.

Never store real credentials, JWT secrets, or other secret values in:

- `.env` or other files in the repository,
- `application.properties` or `application-dev.properties`,
- frontend configuration,
- documentation, tickets, chat, or shell history.

`.gitignore` excludes `.env`, `.env.*` variants, `*.local`, and
`application-local.properties`, while keeping `.env.example` tracked. Ignoring a
file prevents accidental Git tracking; it does not make local plaintext storage
safe.

## 2. Required runtime variables

| Variable | Spring property | Rules |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `spring.datasource.url` | PostgreSQL JDBC URL. Defaults to `jdbc:postgresql://localhost:5432/inventory_db` when omitted; supply it explicitly when the target database differs. |
| `SPRING_DATASOURCE_USERNAME` | `spring.datasource.username` | No default. Must be the least-privilege runtime role `inventory_app`, not a migration role or PostgreSQL superuser. |
| `SPRING_DATASOURCE_PASSWORD` | `spring.datasource.password` | No default. Supply the `inventory_app` password from an approved external secret source. |
| `APP_JWT_SECRET` | `app.jwt.secret` | No default. Must be a standard Base64 value that decodes to at least 32 bytes. |

### JWT secret requirements

- Use **standard Base64** encoding (not Base64URL and not a raw or quoted value).
- The decoded secret must be **at least 32 bytes** long.
- Generate the secret with approved cryptographic tooling and store it outside
  the repository, for example in an approved secret manager or OS/process
  environment supplied at launch.
- Never commit, print, log, paste into documentation, or pass the secret on a
  command line.
- Startup fails if `APP_JWT_SECRET` is missing, blank, not valid standard Base64,
  or decodes to fewer than 32 bytes.

Examples below are placeholders only:

```text
SPRING_DATASOURCE_URL=jdbc:postgresql://<approved-host>:<port>/<database>
SPRING_DATASOURCE_USERNAME=inventory_app
SPRING_DATASOURCE_PASSWORD=<externally-supplied-password>
APP_JWT_SECRET=<externally-supplied-standard-base64-secret>
```

## 3. IntelliJ local launch setup

The existing Spring Boot Run Configuration
(`InventoryManagementSystemApplication`) does not currently define these
environment variables. To supply them through IntelliJ using externally
provided values:

1. Obtain the values from the approved external environment/secret source.
   Do not copy real values into project files, this document, or version control.
2. Open **Run > Edit Configurations...** and select the
   `InventoryManagementSystemApplication` Spring Boot configuration.
3. In **Environment variables**, add the required variable names using the
   externally supplied values. A placeholder-shaped layout is:

   ```text
   SPRING_DATASOURCE_URL=jdbc:postgresql://<approved-host>:<port>/<database>;SPRING_DATASOURCE_USERNAME=inventory_app;SPRING_DATASOURCE_PASSWORD=<externally-supplied-password>;APP_JWT_SECRET=<externally-supplied-standard-base64-secret>
   ```

4. Keep the Spring profile at its normal/default value. Do not activate the
   `dev` profile for integration testing (see Section 4).
5. Be aware that IntelliJ may persist Run Configuration environment values in
   local `.idea/workspace.xml`, which is ignored by Git but still stores
   plaintext locally. Use IntelliJ only when local persistence is acceptable;
   otherwise use an approved external secret-injection mechanism. Clear
   sensitive values from the Run Configuration after use when appropriate.

The Maven wrapper scripts (`mvnw` / `mvnw.cmd`) do not load `.env` files or
inject these backend variables; they are not a secret-management mechanism.

## 4. Spring profile: use the normal/default profile

Use the **normal/default profile** for local integration testing. No additional
profile activation is required.

`application-dev.properties` enables:

- `spring.jpa.show-sql=true`
- `logging.level.org.hibernate.orm.jdbc.bind=TRACE`

The `dev` profile therefore logs SQL statements and JDBC bind parameter values,
which can expose sensitive or personal data in logs. Do not activate `dev` for
integration testing or with real data, and never commit logs containing those
values.

## 5. Database credentials and schema ownership boundary

Runtime datasource credentials must belong to the least-privilege
`inventory_app` role:

- Use `inventory_app` only for the backend runtime datasource variables.
- Never use the PostgreSQL `postgres` superuser or the migration login
  (`inventory_migrator`) as the application runtime user.
- `inventory_app` must not own tables, must not have `CREATE` on schema
  `public`, must not access `flyway_schema_history`, and must not hold `ALTER`
  or table-ownership privileges.
- Runtime grants are applied separately after approved migrations, using the
  minimum privileges documented in `docs/settings-v1-runtime-grants.sql`.
- Keep `spring.jpa.hibernate.ddl-auto=validate`. Flyway is an external DBA/CI
  runner; the Spring Boot application does not run migrations at startup and
  must not be given Flyway runtime dependencies.

Database migration, grants, backup, and schema verification are separate
approval-gated phases. This document does not authorize or perform them.

## 6. Optional ADMIN bootstrap variables

Bootstrap ADMIN provisioning is optional. Supply **all four** variables together
using externally supplied values, or leave **all four** blank:

- `APP_BOOTSTRAP_ADMIN_USERNAME`
- `APP_BOOTSTRAP_ADMIN_EMAIL`
- `APP_BOOTSTRAP_ADMIN_PASSWORD`
- `APP_BOOTSTRAP_ADMIN_FULL_NAME`

Rules:

- If all four are blank, the bootstrap runner does nothing and startup continues.
- If any one is non-blank and any required variable is missing or blank, startup
  fails and reports the missing variable names.
- The password must be **8–72 UTF-8 bytes** long.
- A successful bootstrap creates an enabled `ADMIN` account with a BCrypt
  password hash and the `bootstrap-admin` marker. Repeated startup with the same
  configured username and email performs an idempotent verification; conflicts
  with existing accounts fail startup.
- Do not provide real credentials in this document, source files, or repository
  configuration. Obtain them from the approved external secret/environment
  source.
- With self-registration disabled by default, ensure an enabled ADMIN exists
  through an approved path before integration testing.
- After the bootstrap account has been created and verified, remove the optional
  bootstrap variables from the launch environment unless there is a specific
  approved reason to retain them.

## 7. Related optional runtime settings

These variables have secure defaults and are not required to be set for the
default local setup:

| Variable | Default | Rules |
|---|---|---|
| `APP_JWT_ISSUER` | `inventory-management-system` | Must not be blank. |
| `APP_JWT_ACCESS_TTL` | `60m` | Must be a positive duration. |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated valid HTTP(S) origins; wildcards and path/query/user-info forms are rejected. |
| `APP_SECURITY_REGISTRATION_ENABLED` | `false` | Leave `false` unless self-registration is explicitly approved. When enabled, registrations receive the `VIEWER` role. |

## 8. Pre-launch verification checklist

Before launching the backend for integration testing, confirm:

- [ ] The four required variables are present in the launch environment
      (verify names/presence only; never print values).
- [ ] `SPRING_DATASOURCE_USERNAME` is `inventory_app`, with credentials supplied
      externally and not from a repository file.
- [ ] `APP_JWT_SECRET` is standard Base64 decoding to at least 32 bytes and is
      stored outside the repository.
- [ ] `.env` is not relied upon for automatic Spring Boot loading.
- [ ] The normal/default profile is active; `dev` is not active.
- [ ] Bootstrap ADMIN variables are either all four supplied or all four blank.
- [ ] Required database migration, runtime grants, schema verification, and a
      verified backup have been completed under separately approved procedures.
- [ ] `spring.jpa.hibernate.ddl-auto=validate` remains unchanged.

## 9. References

- `src/main/resources/application.properties` — runtime property placeholders
  and defaults (`ddl-auto=validate`).
- `src/main/resources/application-dev.properties` — SQL and JDBC bind `TRACE`
  logging.
- `.env.example` — variable-name template; not automatically loaded.
- `.gitignore` — environment-file protections.
- `src/main/java/com/ayman/inventorymanagementsystem/config/AppJwtProperties.java`
  — JWT secret, issuer, and TTL validation.
- `src/main/java/com/ayman/inventorymanagementsystem/bootstrap/BootstrapAdminRunner.java`
  and `BootstrapAdminService.java` — optional ADMIN bootstrap rules.
- `src/main/java/com/ayman/inventorymanagementsystem/security/PasswordPolicy.java`
  — password byte-length policy.
- `docs/settings-v1-runtime-grants.sql` — least-privilege runtime grant proposal.
- `docs/settings-v1-dba-migration-runbook.md` — DBA migration, role separation,
  backup, verification, and rollback procedure.
