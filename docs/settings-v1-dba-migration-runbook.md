# Settings V1 and V2 — DBA-Controlled Migration Runbook

> **Execution status:** Preparation only. Creating or editing these files did **not**
> execute SQL, connect to PostgreSQL, or change database permissions. **Migration
> execution is a separate phase and requires explicit approval before any command below
> is run.**

## 1. Scope and safety rules

This runbook covers migrations:

- `src/main/resources/db/migration/V1__settings_v1.sql`
- `src/main/resources/db/migration/V2__add_tr_ar_language_support.sql`

**V1** creates exactly five Settings tables:

1. `company_settings`
2. `company_logo`
3. `inventory_settings`
4. `regional_settings`
5. `user_preferences`

**V2** is a forward-only, additive migration that widens only the two language CHECK
constraints on the existing Settings V1 tables so the supported languages are `EN`,
`TR`, `FR`, and `AR`. It does not create or drop tables, add or alter columns, change
defaults or nullability, modify data, or touch runtime grants. Existing `EN` defaults
and `user_preferences.language = NULL` inheritance behavior remain unchanged.

Neither V1 nor V2 alters any of the nine existing business tables or the existing
`app_users` structure, and they must not update existing products, purchases, sales,
stock movements, or users.

Non-negotiable rules:

- **Never execute migrations as `inventory_app`.**
- `inventory_app` must never receive `CREATE` on schema `public`.
- `inventory_app` must never own any new table.
- `inventory_app` must not access `flyway_schema_history`.
- Migration credentials stay outside `application.properties`,
  `application-dev.properties`, frontend configuration, and the repository.
- Flyway is an external DBA/CI runner only. The Spring Boot application must not run
  migrations at startup and keeps `spring.jpa.hibernate.ddl-auto=validate`.
- Do not modify `pom.xml` or add Flyway runtime dependencies for this migration.
- `FLYWAY_URL` must be credential-free. `FLYWAY_PASSWORD` must be injected through the
  approved process-scoped secret mechanism. Never place passwords in command arguments,
  scripts, reports, or logs, and never print secret values during validation.
- No `GRANT ALL PRIVILEGES`, no default privileges, and no broad schema grants.
- Do not use `postgres` credentials in application configuration.
- Do not run any statement in this runbook until the migration execution phase is
  separately approved.
- Never edit or re-run an already-applied migration file; schema changes after V1 must
  be delivered as a new forward migration (V2).
- V2 must be applied by the existing table owner (the V1 migration administrator);
  `inventory_app` must never receive `ALTER` or table-ownership privileges to run it.
- V1 is the M1 execution phase and must be applied separately with `-target=1`. M1 leaves
  V2 pending; V2 must never be applied during M1. V2 requires a separately approved
  later execution with `-target=2` after the Section 3.1 checks and a fresh pre-V2
  backup/restore rehearsal.

## 2. Roles and credential separation

### 2.1 Runtime role: `inventory_app`

- Used only by the backend application through its existing runtime datasource
  environment variables.
- Keeps its existing restriction: no `CREATE` privilege on schema `public`.
- Does not own Settings tables or `flyway_schema_history`.
- Receives only the minimum runtime column-level grants proposed in
  `docs/settings-v1-runtime-grants.sql`, applied after the migration. The file
  remains `PROPOSAL — NOT EXECUTED` until separately approved and applied; live
  privileges remain unverified until the read-only checks in Section 5.6 are run.
- V2 does not change that grant file or add runtime privileges: its existing
  column-level `SELECT` and `UPDATE` grants on `language` already cover the
  widened values.
- Must never receive migration credentials.

### 2.2 Dedicated migration login procedure: `inventory_migrator`

Use this procedure only when the DBA approves a dedicated migration login. The
examples use `inventory_migrator` as the dedicated login name. It is used only by the
DBA or CI migration job and is never used by the application at runtime.

The migration login must not be given credentials in the repository or application
configuration. Provision the login and set its password through the DBA's secure
secret-management process. Do not put a password in SQL, shell history, command
arguments, or checked-in files.

Temporary privileges required for this migration:

- `CONNECT` on the application database.
- `USAGE` and `CREATE` on schema `public` so the migration login can create its
  objects and Flyway history table in `public`.
- `REFERENCES (id)` on `public.app_users` so the migration login can create the
  foreign keys referencing `app_users(id)`.

These are granted only for the approved migration window. The exact statements are
examples for the DBA and require approval before execution.

```sql
-- Example placeholders only. Run as a DBA/object owner, never as inventory_app.
-- Dedicated migration login only; do not hardcode passwords.
GRANT CONNECT ON DATABASE inventory_db TO inventory_migrator;
GRANT USAGE, CREATE ON SCHEMA public TO inventory_migrator;
GRANT REFERENCES (id) ON TABLE public.app_users TO inventory_migrator;
```

Do not grant `CREATE` on `public` to `inventory_app`. Do not make `inventory_app` a
member of the migration login.

**V2 privilege note:** `V2__add_tr_ar_language_support.sql` issues only `ALTER TABLE`
statements against `public.regional_settings` and `public.user_preferences`. It must run
as the current owner of those tables (the V1 migration administrator). V2 does not
create objects or foreign keys, so it does not require schema `CREATE` or
`REFERENCES (id)` on `app_users`; do not grant either for V2. If the dedicated
`inventory_migrator` login was disabled after V1, the DBA must separately approve
temporarily restoring only the login/connect/schema-usage access needed for that
existing owner for the V2 window, then repeat the cleanup and active-session checks.
If `postgres` owns the tables under Section 2.3, use the DBA `postgres` procedure.

After a successful migration and verification, revoke the temporary schema `CREATE`
and column-level `REFERENCES` privileges, and disable login for the dedicated
migration account.

**Cleanup ownership (mandatory):** The DBA/superuser or an authorized grantor must
execute all three cleanup actions:

- `REVOKE CREATE ON SCHEMA public FROM inventory_migrator;`
- `REVOKE REFERENCES (id) ON TABLE public.app_users FROM inventory_migrator;`
- `ALTER ROLE inventory_migrator NOLOGIN;`

Do **not** instruct `inventory_migrator` to revoke privileges it may not own or to
alter its own login attributes. A non-superuser migration login may lack permission to
run these statements.

```sql
-- DBA/superuser or authorized grantor only.
-- Do not run this cleanup as inventory_migrator.
-- Cleanup for the dedicated migration login only.
-- Never apply these statements to postgres.
-- The migration login keeps ownership of the tables it created.
REVOKE CREATE ON SCHEMA public FROM inventory_migrator;
REVOKE REFERENCES (id) ON TABLE public.app_users FROM inventory_migrator;
ALTER ROLE inventory_migrator NOLOGIN;
-- Optional hardening when the account is not needed between migrations:
-- REVOKE CONNECT ON DATABASE inventory_db FROM inventory_migrator;
-- REVOKE USAGE ON SCHEMA public FROM inventory_migrator;
```

**Existing migration sessions (mandatory):** `ALTER ROLE inventory_migrator NOLOGIN;`
prevents new logins but does **not** terminate sessions that are already connected.
After running it, the DBA/superuser must verify that no active `inventory_migrator`
sessions remain. Run the following check as the DBA/superuser:

```sql
SELECT pid, usename, application_name, client_addr, state, backend_start
FROM pg_catalog.pg_stat_activity
WHERE usename = 'inventory_migrator';
```

Expected: zero rows. If any rows are returned, the DBA must investigate and terminate
those sessions through the approved DBA procedure before closing the migration window.

`ALTER ROLE inventory_migrator NOLOGIN;` applies only when a dedicated migration
login is used. Never run it against `postgres` or any DBA superuser account. Future
migrations must be separately approved and may temporarily restore the required login
and privileges for the migration window.

Revoking schema `CREATE` does not transfer table ownership. All five new application
tables and the Flyway history table remain owned by the migration login.

### 2.3 DBA `postgres` procedure

Use this procedure when the DBA executes the migration directly with `postgres`
instead of the dedicated login.

- `postgres` already has the privileges needed to create the Settings tables, the
  foreign keys referencing `public.app_users`, and `public.flyway_schema_history`.
- Do **not** run the temporary `GRANT` or `REVOKE` statements from Section 2.2 against
  `postgres`, and do not alter `postgres` login state.
- Do **not** run `ALTER ROLE postgres NOLOGIN;` under any circumstances.
- All five new application tables and `flyway_schema_history` will be owned by
  `postgres`. This ownership is acceptable only when the DBA approves `postgres` as
  the migration administrator.
- In the Flyway commands later in this runbook, use the DBA-selected `postgres` login
  as `FLYWAY_USER`, and skip the dedicated-login privilege and `NOLOGIN` steps.
- The same ownership-based procedure applies to V2 when `postgres` owns
  `regional_settings` and `user_preferences`.
- Never place `postgres` credentials in application configuration or the repository.

Do not leave standing `CREATE` or `REFERENCES` grants for convenience on any account.
Future migrations must receive separately approved temporary privileges.

## 3. Pre-migration approval and backup

### 3.0 V1 pre-migration approval and backup

Before touching the target database for the **V1** migration:

1. Confirm explicit approval for the **DBA execution phase**, separate from the
   preparation approval.
2. Confirm the target database and environment.
3. Confirm `inventory_app` currently has no `CREATE` privilege on schema `public` and
   record its current privileges.
4. Confirm the migration account (dedicated role or `postgres`) and that its
   credentials are supplied outside application configuration.
5. Take a full database backup using the DBA backup procedure. Use a secure
   connection method; do not put a password in the command line.
6. Record backup checksum and backup location.
7. Restore the backup to a disposable database copy.
8. On the disposable copy, confirm:
   - the existing nine business tables and `app_users` exist;
   - the five Settings tables and `flyway_schema_history` do not exist;
   - baseline row counts for `app_users` and all nine existing business tables
     (`categories`, `customers`, `products`, `purchase_items`, `purchases`,
     `sale_items`, `sales`, `stock_movements`, `suppliers`) match the target
     snapshot.

Example verification queries (read-only):

```sql
SELECT tablename AS table_name, tableowner
FROM pg_catalog.pg_tables
WHERE schemaname = 'public'
  AND tablename IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences',
      'flyway_schema_history'
  )
ORDER BY tablename;
```

```sql
SELECT 'app_users' AS table_name, count(*) AS row_count FROM public.app_users
UNION ALL SELECT 'categories', count(*) FROM public.categories
UNION ALL SELECT 'customers', count(*) FROM public.customers
UNION ALL SELECT 'products', count(*) FROM public.products
UNION ALL SELECT 'purchase_items', count(*) FROM public.purchase_items
UNION ALL SELECT 'purchases', count(*) FROM public.purchases
UNION ALL SELECT 'sale_items', count(*) FROM public.sale_items
UNION ALL SELECT 'sales', count(*) FROM public.sales
UNION ALL SELECT 'stock_movements', count(*) FROM public.stock_movements
UNION ALL SELECT 'suppliers', count(*) FROM public.suppliers;
```

Capture and retain this pre-migration row-count snapshot for every table above. It is
the baseline for the post-migration preservation check in Section 5.4.

A backup restore exercise is required before the production execution window. Do not
run rollback tests against the target database.

### 3.1 V2 pre-migration approval and verification (existing V1 database)

V2 applies to an existing V1 database. Before touching the target database for V2:

1. Confirm explicit approval for the **V2 DBA execution phase**, separate from the V1
   execution and from preparation.
2. Confirm the target database, environment, and full backup/restore procedure using
   the DBA backup process. Record the backup checksum and location. Restore the backup
   to a disposable copy for the V2 migration and rollback rehearsal.
3. Confirm V1 completed successfully and no unexpected later migration exists.
4. Confirm the account that will run V2 owns both `regional_settings` and
   `user_preferences` (the V1 migration administrator). Table ownership is required for
   `ALTER TABLE`; do not grant ownership or schema `CREATE` to `inventory_app`.
5. Confirm the two existing language constraints have the V1 definitions and capture
   the column definitions and Settings data as the pre-V2 baseline.
6. Confirm existing data contains only values accepted by V1: `regional_settings.language`
   in `EN`/`FR` and `user_preferences.language` in `EN`/`FR`/`NULL`. If unexpected
   values exist, stop; V2 must not silently rewrite or delete data.
7. Rehearse V2 and its rollback on the disposable copy before the production window.

Example read-only verification queries:

```sql
SELECT installed_rank, version, description, type, success
FROM public.flyway_schema_history
ORDER BY installed_rank;
```

Expected before V2: baseline version `0`, `V1__settings_v1.sql` version `1` with
`success = true`, and no V2 row yet.

```sql
SELECT c.relname AS table_name, pg_catalog.pg_get_userbyid(c.relowner) AS table_owner
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND c.relname IN ('regional_settings', 'user_preferences')
ORDER BY c.relname;
```

Expected: both tables are owned by the migration administrator (for example the
dedicated migration login or the DBA-approved `postgres` owner), not `inventory_app`.

```sql
SELECT c.relname AS table_name,
       con.conname,
       pg_catalog.pg_get_constraintdef(con.oid) AS definition
FROM pg_catalog.pg_constraint AS con
JOIN pg_catalog.pg_class AS c ON c.oid = con.conrelid
JOIN pg_catalog.pg_namespace AS n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND con.conname IN (
      'ck_regional_settings_language',
      'ck_user_preferences_language'
  )
ORDER BY c.relname, con.conname;
```

Expected before V2: both constraints are present and restrict language to `EN`/`FR`
(with `language IS NULL OR ...` on `user_preferences`).

```sql
SELECT table_name, column_name, data_type, character_maximum_length,
       column_default, is_nullable
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name IN ('regional_settings', 'user_preferences')
  AND column_name = 'language'
ORDER BY table_name;
```

Expected: `regional_settings.language` is `character varying(8)`, `NOT NULL`, default
`'EN'`; `user_preferences.language` is `character varying(8)`, nullable, with no
default. These attributes must remain unchanged after V2.

```sql
SELECT id, language FROM public.regional_settings ORDER BY id;

SELECT user_id, language, time_zone, date_format, number_format, updated_at
FROM public.user_preferences
ORDER BY user_id;
```

Retain the results (and the row counts) as the pre-V2 data baseline for comparison in
Section 5.8.

```sql
SELECT 'regional_settings' AS source, language, count(*) AS row_count
FROM public.regional_settings
WHERE language IS NULL OR language NOT IN ('EN', 'FR')
GROUP BY language
UNION ALL
SELECT 'user_preferences', language, count(*)
FROM public.user_preferences
WHERE language IS NOT NULL AND language NOT IN ('EN', 'FR')
GROUP BY language;
```

Expected: zero rows. Stop if any row is returned; investigate under the DBA process
before applying V2.

## 4. Flyway CLI / external runner procedure

Flyway runs outside Spring Boot, under the migration account. The application does
not include Flyway runtime startup configuration and is not restarted to perform the
migration.

Use the installed Flyway CLI at `C:\Tools\flyway-13.15.0\flyway.cmd` with:

- migration JDBC URL supplied by the DBA/runner environment (`FLYWAY_URL` in the
  PowerShell examples); `FLYWAY_URL` must be credential-free and must not contain
  embedded usernames, passwords, or other userinfo;
- migration username from the dedicated migration login or `postgres`
  (`FLYWAY_USER`);
- migration password injected through the approved process-scoped secret mechanism
  (`FLYWAY_PASSWORD`), never stored in the repository, never placed in command
  arguments, scripts, reports, or logs, and never printed during validation;
- migration location fixed to the actual directory
  `C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration`;
  every command below passes this directory directly;
- default schema `public`;
- history table `flyway_schema_history` in `public`.

The following commands are examples only. `FLYWAY_PASSWORD` is injected through the
approved process-scoped secret mechanism. Never pass a password with `-password`, `-p`,
or any other command argument, and never echo, log, print, or store it in the
repository, scripts, or reports. When the DBA `postgres` procedure in Section 2.3 is
used, set the migration user to that DBA-selected `postgres` login and skip the
dedicated-login privilege and `NOLOGIN` steps.

#### Windows PowerShell 5.1 examples

PowerShell 5.1 does not use `\` for line continuation. These examples use single-line
commands. The migration location is bound directly to the actual directory for this
checkout; do not substitute another path or rely on a default `sql` folder. Expect the
DBA to inject `FLYWAY_URL`, `FLYWAY_USER`, and `FLYWAY_PASSWORD` into the migration
process environment without printing or logging them. Flyway reads `FLYWAY_PASSWORD`
from that environment; it is never placed in command arguments. If validating the
environment, check only that required variables are non-empty; never print or log their
values.

```powershell
# Verify connectivity and history before doing anything.
& 'C:\Tools\flyway-13.15.0\flyway.cmd' "-url=$env:FLYWAY_URL" "-user=$env:FLYWAY_USER" "-locations=filesystem:C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration" "-defaultSchema=public" "-table=flyway_schema_history" info

# Baseline once at version 0 only when no history table exists.
& 'C:\Tools\flyway-13.15.0\flyway.cmd' "-url=$env:FLYWAY_URL" "-user=$env:FLYWAY_USER" "-locations=filesystem:C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration" "-defaultSchema=public" "-table=flyway_schema_history" "-baselineVersion=0" baseline

# M1: apply V1 only. V2 remains pending because target is capped at version 1.
& 'C:\Tools\flyway-13.15.0\flyway.cmd' "-url=$env:FLYWAY_URL" "-user=$env:FLYWAY_USER" "-locations=filesystem:C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration" "-defaultSchema=public" "-table=flyway_schema_history" "-target=1" migrate

# Confirm Flyway history after M1; V2 must still be pending.
& 'C:\Tools\flyway-13.15.0\flyway.cmd' "-url=$env:FLYWAY_URL" "-user=$env:FLYWAY_USER" "-locations=filesystem:C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration" "-defaultSchema=public" "-table=flyway_schema_history" info
```

Backtick continuation is also valid in PowerShell 5.1 when the backtick is the final
character on the line with no trailing spaces:

```powershell
& 'C:\Tools\flyway-13.15.0\flyway.cmd' "-url=$env:FLYWAY_URL" "-user=$env:FLYWAY_USER" `
  "-locations=filesystem:C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration" `
  "-defaultSchema=public" "-table=flyway_schema_history" info
```

Only the Windows PowerShell examples above are approved for this Windows host. Do not
rely on a PATH-resolved Flyway command or a different migration directory. If a
different DBA/CI host is ever approved, its executable path and migration location must
be separately reviewed and documented before use.

### 4.1 Baseline the existing non-empty database at version 0

The existing application schema was not created by Flyway and has no history table.
On the first run, baseline it once at version **0** using the migration account. Use
the `baseline` command from the Windows PowerShell example block above, including
`-baselineVersion=0`.

Important:

- Baseline version must be `0`, not Flyway's default `1`; otherwise
  `V1__settings_v1.sql` may be treated as covered instead of applied.
- Run baseline once, only when `flyway_schema_history` does not already exist.
- If a history table already exists, stop and inspect it with the `info` command from
  the Windows PowerShell example block above; do not baseline again.
- V2 on an existing V1 database does not use `baseline` again; the baseline and
  `flyway_schema_history` already exist. Only use `baseline` once for the initial
  non-empty database before V1.
- The baseline is metadata only. It does not alter existing tables or data.

### 4.2 Execute V1 (M1)

After the baseline, run the M1 `migrate` command from the Windows PowerShell example
block above exactly as shown. That command includes `-target=1`, so **M1 applies V1
only and leaves V2 pending**. Then run the `info` command from the same example block
and confirm the baseline row at version `0`, the V1 row at version `1` with
`success = true`, and no V2 row (V2 must still be listed as pending).

Do not remove `-target=1` and do not run an untargeted `migrate`. The presence of
`V2__add_tr_ar_language_support.sql` in the migration directory does not authorize M1
to apply it. **V2 must never run during M1.** V2 requires a separately approved later
execution after the Section 3.1 checks, a fresh pre-V2 backup, and disposable restore
and rollback rehearsal, using the Section 4.3 command with `-target=2`.

Only after M1 migration and verification succeed:

1. Apply `docs/settings-v1-runtime-grants.sql` as the migration administrator/table
   owner (once, after V1 has created the five tables and M1 has been verified, before
   any V2 execution). No additional grant file is needed for V2.
2. Verify runtime privileges using Section 5.6. B1's `inventory_app` row is checked
   here; its `inventory_migrator` `rolcanlogin = false` expectation applies only
   after the cleanup in step 3.
3. If the dedicated `inventory_migrator` login was used, have the DBA/superuser or
   authorized grantor revoke its temporary schema `CREATE` and column-level
   `REFERENCES` privileges, run `ALTER ROLE inventory_migrator NOLOGIN;`, and verify
   that no active `inventory_migrator` sessions remain, as described in Section 2.2.
   Do not run cleanup as `inventory_migrator`. After cleanup, confirm
   `inventory_migrator.rolcanlogin = false` with the post-cleanup check at the end of
   Section 5.6; if B1 was run before this cleanup, re-check its
   `inventory_migrator` row afterward.
4. If the DBA `postgres` procedure was used, do not grant or revoke temporary
   privileges on `postgres` and do not alter `postgres` login state.
5. Start the application with `spring.jpa.hibernate.ddl-auto=validate`.

Do not apply the grant file before the five tables exist. Do not execute the grant
file as `inventory_app`.

### 4.3 Execute V2 (separately approved later V2 window only)

This section applies only when M1/V1 has completed and been verified, V2 is still
pending, and the **V2 execution phase** has been separately approved later. V2 is never
part of M1 and must not be executed in the M1 run. Preserve the external DBA/Flyway
runner model: do not enable Flyway or automatic migrations in Spring Boot, do not modify
`pom.xml` or `application.properties`, and never run V2 as `inventory_app`.

1. Complete Section 3.1 pre-migration verification, including a fresh pre-V2 backup and
   disposable restore/rollback rehearsal, and confirm the separate V2 execution approval.
2. Confirm the chosen migration account (the existing owner of both tables from V1, or
   the DBA-approved `postgres` owner) is being used. For the dedicated
   `inventory_migrator` procedure, any temporary restoration of login/connect access
   must be separately approved; do not grant schema `CREATE` or `REFERENCES (id)` on
   `app_users` for V2.
3. Confirm `FLYWAY_URL` is credential-free and that `FLYWAY_URL`, `FLYWAY_USER`, and
   `FLYWAY_PASSWORD` were injected into the process environment through the approved
   mechanism without printing or logging their values. Then run:

   ```powershell
   & 'C:\Tools\flyway-13.15.0\flyway.cmd' "-url=$env:FLYWAY_URL" "-user=$env:FLYWAY_USER" "-locations=filesystem:C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration" "-defaultSchema=public" "-table=flyway_schema_history" info
   ```

   Confirm V1 is applied, V2 is pending, and no unexpected later migration exists.

4. Run the separately approved V2 migration with `-target=2`. Do not invoke the
   migration from the application and do not omit `-target=2`.

   ```powershell
   & 'C:\Tools\flyway-13.15.0\flyway.cmd' "-url=$env:FLYWAY_URL" "-user=$env:FLYWAY_USER" "-locations=filesystem:C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration" "-defaultSchema=public" "-table=flyway_schema_history" "-target=2" migrate
   ```

5. Run the `info` command again and confirm
   `V2__add_tr_ar_language_support.sql` is recorded with version `2`, type `SQL`, and
   `success = true`.

   ```powershell
   & 'C:\Tools\flyway-13.15.0\flyway.cmd' "-url=$env:FLYWAY_URL" "-user=$env:FLYWAY_USER" "-locations=filesystem:C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration" "-defaultSchema=public" "-table=flyway_schema_history" info
   ```

6. Complete the post-migration verification in Sections 5.8 and 5.4, then confirm the
   existing runtime grants in Section 5.6 still hold. Do not grant new privileges and
   do not execute `docs/settings-v1-runtime-grants.sql` as `inventory_app`.
7. If the dedicated `inventory_migrator` login was used, repeat the Section 2.2 cleanup
   (`ALTER ROLE inventory_migrator NOLOGIN;` by the DBA/superuser or authorized
   grantor and active-session check). If the DBA `postgres` procedure was used, do not
   grant/revoke temporary privileges or run `NOLOGIN` on `postgres`.

V2 is a single forward migration; do not run its two `ALTER TABLE` statements manually
in separate sessions. Flyway on PostgreSQL executes the migration file transactionally,
so a failure adding a new constraint rolls back the drop as part of the same migration.

## 5. Post-migration verification

### 5.1 Tables and ownership

Expect exactly the five new application tables plus Flyway metadata, all owned by the
migration administrator (for example `inventory_migrator` or `postgres`), not
`inventory_app`.

```sql
SELECT tablename AS table_name, tableowner
FROM pg_catalog.pg_tables
WHERE schemaname = 'public'
  AND tablename IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences',
      'flyway_schema_history'
  )
ORDER BY tablename;
```

### 5.2 Columns, defaults, and constraints

```sql
SELECT table_name, column_name, data_type, column_default, is_nullable
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
ORDER BY table_name, ordinal_position;
```

Confirm the approved defaults, in particular:

- `default_currency = 'USD'`
- `default_minimum_stock = 0`
- `low_stock_rule = 'AT_OR_BELOW'`
- `purchase_cost_policy = 'WEIGHTED_AVERAGE'`
- `language = 'EN'`
- `time_zone = 'UTC'`
- `date_format = 'DMY_SLASH'`
- `number_format = 'COMMA_DOT'`

```sql
SELECT 'public.' || c.relname AS table_name,
       con.conname,
       con.contype,
       pg_catalog.pg_get_constraintdef(con.oid) AS definition
FROM pg_catalog.pg_constraint AS con
JOIN pg_catalog.pg_class AS c ON c.oid = con.conrelid
WHERE con.connamespace = 'public'::regnamespace
  AND con.conrelid IN (
      'public.company_settings'::regclass,
      'public.company_logo'::regclass,
      'public.inventory_settings'::regclass,
      'public.regional_settings'::regclass,
      'public.user_preferences'::regclass
  )
ORDER BY c.relname, con.conname;
```

Verify foreign keys and delete behavior:

- `company_logo.company_settings_id` → `company_settings.id` with `ON DELETE CASCADE`.
- `user_preferences.user_id` → `app_users.id` with `ON DELETE CASCADE`.
- `updated_by` references in `company_settings`, `company_logo`,
  `inventory_settings`, and `regional_settings` → `app_users.id` with
  `ON DELETE SET NULL`.
- Singleton checks exist on `company_settings`, `inventory_settings`, and
  `regional_settings` (`id = 1`).
- Logo size/type checks exist on `company_logo`.
- Enum/allowed-value checks exist for language, date format, number format,
  low-stock rule, purchase cost policy, and currency pattern.

### 5.3 Seeded singleton rows

Expect one row with `id = 1` in each singleton table, with these values:

```sql
SELECT id, company_name, address, phone, business_email
FROM public.company_settings;

SELECT id, default_currency, default_minimum_stock, low_stock_rule,
       purchase_cost_policy
FROM public.inventory_settings;

SELECT id, language, time_zone, date_format, number_format
FROM public.regional_settings;

SELECT count(*) AS user_preference_rows FROM public.user_preferences;
```

Expected:

- `company_settings`: one row, `id = 1`, blank company text fields.
- `inventory_settings`: one row, `id = 1`, defaults listed above.
- `regional_settings`: one row, `id = 1`, defaults listed above.
- `user_preferences`: zero rows initially.

### 5.4 Existing data preservation

Before/after row counts are mandatory for `app_users` and all nine existing business
tables. Run the same query on the target database after migration:

```sql
SELECT 'app_users' AS table_name, count(*) AS row_count FROM public.app_users
UNION ALL SELECT 'categories', count(*) FROM public.categories
UNION ALL SELECT 'customers', count(*) FROM public.customers
UNION ALL SELECT 'products', count(*) FROM public.products
UNION ALL SELECT 'purchase_items', count(*) FROM public.purchase_items
UNION ALL SELECT 'purchases', count(*) FROM public.purchases
UNION ALL SELECT 'sale_items', count(*) FROM public.sale_items
UNION ALL SELECT 'sales', count(*) FROM public.sales
UNION ALL SELECT 'stock_movements', count(*) FROM public.stock_movements
UNION ALL SELECT 'suppliers', count(*) FROM public.suppliers;
```

Compare every result with the pre-migration snapshot captured in Section 3. All counts
must be identical for:

- `app_users`
- `categories`
- `customers`
- `products`
- `purchase_items`
- `purchases`
- `sale_items`
- `sales`
- `stock_movements`
- `suppliers`

Also verify no pre-existing table columns were altered. The V1 migration only contains
`CREATE TABLE` for the five new tables and `INSERT` into three new singleton tables;
V2 contains only the two `ALTER TABLE` statements that replace the language CHECK
constraints and performs no DML.

### 5.5 Flyway history

```sql
SELECT installed_rank, version, description, type, success
FROM public.flyway_schema_history
ORDER BY installed_rank;
```

Expected:

- Baseline row with version `0`, type `BASELINE`, success `true`.
- `V1__settings_v1.sql` row with version `1`, type `SQL`, success `true`.
- Immediately after M1, only the baseline and V1 rows may be installed. There must be
  no V2 history row; `V2__add_tr_ar_language_support.sql` must still be pending.
- `V2__add_tr_ar_language_support.sql` row with version `2`, type `SQL`, success
  `true` only after the separately approved later V2 execution with `-target=2`.
- History table is owned by the migration administrator and is not accessible to
  `inventory_app`.

### 5.6 Runtime grants and least-privilege verification

After `docs/settings-v1-runtime-grants.sql` has been separately approved and applied
by the migration administrator/table owner, run the B1–B11 checks below while connected
as `inventory_app`.

**Verification connection rule:** The verification connection for B1–B11 must use
`inventory_app`. The checks evaluate `inventory_app`'s effective privileges and role
relationships. Do **not** use `postgres`, the table-owner account, or
`inventory_migrator` for this verification. These checks are read-only; DBA involvement
is limited to separately approved remediation if a check fails.

The grant file remains `PROPOSAL — NOT EXECUTED` until separately approved and applied,
and the verification SQL below has not been run against the target database. Live
ACLs, ownership, role membership, `PUBLIC` grants, default privileges, and schema
`USAGE` remain unverified until `inventory_app` executes these read-only checks.

V2 does not require any grant change or new grant-file change: the existing
column-level `SELECT` and `UPDATE` grants on `regional_settings.language` and
`user_preferences.language` already cover the widened values. Do not broaden
privileges to apply V2.

```sql
BEGIN TRANSACTION READ ONLY;

-- ============================================================================
-- B1. Role state: inventory_app must be non-privileged. For the dedicated
--     migration login, the rolcanlogin = false expectation applies only after
--     the migrator cleanup step (Section 4.2 step 3 / Section 2.2). If B1 runs
--     before that cleanup, inventory_migrator.rolcanlogin may still be true;
--     that is expected and is not a runtime-grant verification failure.
-- ============================================================================
SELECT r.rolname,
       r.rolsuper,
       r.rolinherit,
       r.rolcreaterole,
       r.rolcreatedb,
       r.rolcanlogin,
       r.rolreplication,
       r.rolbypassrls
FROM pg_catalog.pg_roles AS r
WHERE r.rolname IN ('inventory_app', 'inventory_migrator')
ORDER BY r.rolname;

-- Expected:
-- * inventory_app (NOINHERIT): rolsuper, rolinherit, rolcreaterole,
--   rolcreatedb, rolreplication, and rolbypassrls are false; rolcanlogin is true.
-- * inventory_migrator (when used): rolcanlogin is false after the
--   dedicated-login cleanup in Section 4.2 step 3 / Section 2.2. If B1 is run
--   before cleanup, rolcanlogin = true is expected and is not a runtime-grant
--   failure; after cleanup, the post-cleanup check at the end of this section
--   must confirm rolcanlogin = false.
-- * rolcanlogin alone does not prove no existing session remains; also run the
--   pg_stat_activity check in Section 2.2.

-- ============================================================================
-- B2. Existence, ownership, and ownership-role membership for all five tables.
-- ============================================================================
SELECT c.relname AS table_name,
       c.relkind,
       pg_catalog.pg_get_userbyid(c.relowner) AS owner,
       (c.relowner = r.oid) AS owned_by_inventory_app,
       pg_catalog.pg_has_role(r.oid, c.relowner, 'MEMBER')
           AS app_member_of_owner_role,
       pg_catalog.pg_has_role(r.oid, c.relowner, 'USAGE')
           AS app_inherits_owner_role
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = c.relnamespace
CROSS JOIN pg_catalog.pg_roles AS r
WHERE n.nspname = 'public'
  AND r.rolname = 'inventory_app'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
ORDER BY c.relname;

-- Expected: exactly five rows.
-- * Owner is the migration administrator/table owner, never inventory_app.
-- * owned_by_inventory_app = false.
-- * app_member_of_owner_role = false.
-- * app_inherits_owner_role = false.
-- Zero rows means the role or tables are missing or the test setup is invalid;
-- treat that as a verification failure, not a pass.

-- ============================================================================
-- B3. Expanded table ACLs for all five tables, including PUBLIC and all roles.
-- ============================================================================
SELECT c.relname AS table_name,
       CASE WHEN x.grantee = 0 THEN 'PUBLIC'
            ELSE pg_catalog.pg_get_userbyid(x.grantee)
       END AS grantee,
       x.privilege_type,
       x.is_grantable,
       pg_catalog.pg_get_userbyid(x.grantor) AS grantor
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = c.relnamespace
CROSS JOIN LATERAL pg_catalog.aclexplode(
    COALESCE(c.relacl, pg_catalog.acldefault('r', c.relowner))
) AS x
WHERE n.nspname = 'public'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
ORDER BY c.relname, grantee, x.privilege_type, grantor;

-- Expected:
-- * Owner entries remain, including owner MAINTAIN on PostgreSQL 18.
-- * No inventory_app table-level entries.
-- * No PUBLIC entries.
-- * No grantable entries from this proposal.
-- * This query shows direct table ACLs with built-in defaults substituted when
--   relacl is NULL; inherited role privileges are checked by B4/B5.

-- ============================================================================
-- B4. Effective table-level privileges for inventory_app on all five tables.
-- ============================================================================
SELECT c.relname AS table_name,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'SELECT') AS can_select,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'INSERT') AS can_insert,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'UPDATE') AS can_update,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'DELETE') AS can_delete,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'TRUNCATE') AS can_truncate,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'REFERENCES') AS can_reference,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'TRIGGER') AS can_trigger,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'MAINTAIN') AS can_maintain
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = c.relnamespace
CROSS JOIN pg_catalog.pg_roles AS r
WHERE n.nspname = 'public'
  AND r.rolname = 'inventory_app'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
ORDER BY c.relname;

-- Expected: exactly five rows; every privilege column is false, including
-- can_maintain. This proposal grants only column-level privileges, not
-- table-level privileges. Effective column privileges are checked in B5.

-- ============================================================================
-- B5. Effective column privileges for inventory_app on every column of all
--     five Settings tables. This is the primary least-privilege result matrix.
-- ============================================================================
SELECT c.relname AS table_name,
       a.attnum,
       a.attname AS column_name,
       pg_catalog.has_column_privilege(r.oid, c.oid, a.attnum, 'SELECT')
           AS can_select,
       pg_catalog.has_column_privilege(r.oid, c.oid, a.attnum, 'INSERT')
           AS can_insert,
       pg_catalog.has_column_privilege(r.oid, c.oid, a.attnum, 'UPDATE')
           AS can_update,
       pg_catalog.has_column_privilege(r.oid, c.oid, a.attnum, 'REFERENCES')
           AS can_reference
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = c.relnamespace
JOIN pg_catalog.pg_attribute AS a
  ON a.attrelid = c.oid
 AND a.attnum > 0
 AND NOT a.attisdropped
CROSS JOIN pg_catalog.pg_roles AS r
WHERE n.nspname = 'public'
  AND r.rolname = 'inventory_app'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
ORDER BY c.relname, a.attnum;

-- Expected effective matrix:
--
-- company_settings, company_logo, inventory_settings (all columns):
--   SELECT=false, INSERT=false, UPDATE=false, REFERENCES=false
--
-- regional_settings:
--   id              SELECT=true,  INSERT=false, UPDATE=false, REFERENCES=false
--   language        SELECT=true,  INSERT=false, UPDATE=true,  REFERENCES=false
--   time_zone       SELECT=false, INSERT=false, UPDATE=false, REFERENCES=false
--   date_format     SELECT=false, INSERT=false, UPDATE=false, REFERENCES=false
--   number_format   SELECT=false, INSERT=false, UPDATE=false, REFERENCES=false
--   updated_at      SELECT=false, INSERT=false, UPDATE=false, REFERENCES=false
--   updated_by      SELECT=false, INSERT=false, UPDATE=false, REFERENCES=false
--
-- user_preferences:
--   user_id         SELECT=true,  INSERT=true,  UPDATE=false, REFERENCES=false
--   language        SELECT=true,  INSERT=true,  UPDATE=true,  REFERENCES=false
--   time_zone       SELECT=true,  INSERT=true,  UPDATE=true,  REFERENCES=false
--   date_format     SELECT=true,  INSERT=true,  UPDATE=true,  REFERENCES=false
--   number_format   SELECT=true,  INSERT=true,  UPDATE=true,  REFERENCES=false
--   updated_at      SELECT=true,  INSERT=true,  UPDATE=true,  REFERENCES=false

-- ============================================================================
-- B6. Explicit column ACL entries, including PUBLIC and grantor information.
-- ============================================================================
SELECT c.relname AS table_name,
       a.attname AS column_name,
       CASE WHEN x.grantee = 0 THEN 'PUBLIC'
            ELSE pg_catalog.pg_get_userbyid(x.grantee)
       END AS grantee,
       x.privilege_type,
       x.is_grantable,
       pg_catalog.pg_get_userbyid(x.grantor) AS grantor
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = c.relnamespace
JOIN pg_catalog.pg_attribute AS a
  ON a.attrelid = c.oid
 AND a.attnum > 0
 AND NOT a.attisdropped
CROSS JOIN LATERAL pg_catalog.aclexplode(a.attacl) AS x
WHERE n.nspname = 'public'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
  AND a.attacl IS NOT NULL
ORDER BY c.relname, a.attnum, grantee, x.privilege_type;

-- Expected after applying the proposal:
-- * 20 column-ACL rows total, all grantee = inventory_app, is_grantable =
--   false, grantor = table owner:
--
--   regional_settings.id            SELECT
--   regional_settings.language      SELECT, UPDATE
--
--   user_preferences.user_id        SELECT, INSERT
--   user_preferences.language       SELECT, INSERT, UPDATE
--   user_preferences.time_zone      SELECT, INSERT, UPDATE
--   user_preferences.date_format    SELECT, INSERT, UPDATE
--   user_preferences.number_format  SELECT, INSERT, UPDATE
--   user_preferences.updated_at     SELECT, INSERT, UPDATE
--
-- * No column-ACL rows for company_settings, company_logo, or
--   inventory_settings.
-- * No column-ACL rows for other regional_settings columns.
-- * No PUBLIC rows and no grantable rows.
-- * Any row for another grantor or grantee indicates privileges not removed by
--   the proposal's owner-grantor REVOKE statements; investigate and fail the
--   verification until resolved.

-- ============================================================================
-- B7. Schema ownership, effective schema privileges, and expanded schema ACL.
-- ============================================================================
SELECT n.nspname AS schema_name,
       pg_catalog.pg_get_userbyid(n.nspowner) AS owner,
       (n.nspowner = r.oid) AS owned_by_inventory_app,
       pg_catalog.pg_has_role(r.oid, n.nspowner, 'MEMBER')
           AS app_member_of_schema_owner,
       pg_catalog.has_schema_privilege(r.oid, n.oid, 'USAGE')
           AS app_can_use,
       pg_catalog.has_schema_privilege(r.oid, n.oid, 'CREATE')
           AS app_can_create,
       pg_catalog.has_schema_privilege('public'::name, 'public', 'USAGE')
           AS public_can_use,
       pg_catalog.has_schema_privilege('public'::name, 'public', 'CREATE')
           AS public_can_create
FROM pg_catalog.pg_namespace AS n
CROSS JOIN pg_catalog.pg_roles AS r
WHERE n.nspname = 'public'
  AND r.rolname = 'inventory_app';

-- Expected:
-- * owner is not inventory_app; owned_by_inventory_app = false.
-- * app_member_of_schema_owner = false.
-- * app_can_create = false.
-- * public_can_create = false.
-- * public_can_use may be true in default/hardened public-schema
--   configurations; PUBLIC USAGE on schema public is not added or removed by
--   this proposal.
-- * app_can_use must be true for runtime access. It is an existing
--   prerequisite, not granted by this proposal. If it is false, runtime access
--   is blocked; stop and obtain separately approved schema USAGE remediation.

SELECT CASE WHEN x.grantee = 0 THEN 'PUBLIC'
            ELSE pg_catalog.pg_get_userbyid(x.grantee)
       END AS grantee,
       x.privilege_type,
       x.is_grantable,
       pg_catalog.pg_get_userbyid(x.grantor) AS grantor
FROM pg_catalog.pg_namespace AS n
CROSS JOIN LATERAL pg_catalog.aclexplode(
    COALESCE(n.nspacl, pg_catalog.acldefault('n', n.nspowner))
) AS x
WHERE n.nspname = 'public'
ORDER BY grantee, x.privilege_type;

-- Expected: no inventory_app CREATE and no PUBLIC CREATE. A PUBLIC USAGE entry
-- is acceptable only if already part of the approved schema access setup; this
-- proposal does not change schema ACLs.

-- ============================================================================
-- B8. PUBLIC privileges on Settings tables and columns: expected zero rows.
-- ============================================================================
SELECT 'table' AS object_level,
       c.relname AS object_name,
       x.privilege_type,
       x.is_grantable
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = c.relnamespace
CROSS JOIN LATERAL pg_catalog.aclexplode(
    COALESCE(c.relacl, pg_catalog.acldefault('r', c.relowner))
) AS x
WHERE n.nspname = 'public'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
  AND x.grantee = 0

UNION ALL

SELECT 'column' AS object_level,
       c.relname || '.' || a.attname AS object_name,
       x.privilege_type,
       x.is_grantable
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = c.relnamespace
JOIN pg_catalog.pg_attribute AS a
  ON a.attrelid = c.oid
 AND a.attnum > 0
 AND NOT a.attisdropped
CROSS JOIN LATERAL pg_catalog.aclexplode(a.attacl) AS x
WHERE n.nspname = 'public'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
  AND a.attacl IS NOT NULL
  AND x.grantee = 0

ORDER BY object_level, object_name, privilege_type;

-- Expected: zero rows.

-- ============================================================================
-- B9. Default privileges in the current database.
-- ============================================================================
SELECT pg_catalog.pg_get_userbyid(d.defaclrole) AS creating_role,
       CASE WHEN d.defaclnamespace = 0 THEN '(all schemas)'
            ELSE n.nspname
       END AS target_schema,
       CASE d.defaclobjtype
           WHEN 'r' THEN 'TABLE'
           WHEN 'S' THEN 'SEQUENCE'
           WHEN 'f' THEN 'FUNCTION'
           WHEN 'T' THEN 'TYPE'
           WHEN 'n' THEN 'SCHEMA'
           ELSE d.defaclobjtype::text
       END AS object_type,
       CASE WHEN x.grantee = 0 THEN 'PUBLIC'
            ELSE pg_catalog.pg_get_userbyid(x.grantee)
       END AS grantee,
       x.privilege_type,
       x.is_grantable
FROM pg_catalog.pg_default_acl AS d
LEFT JOIN pg_catalog.pg_namespace AS n
  ON n.oid = d.defaclnamespace
CROSS JOIN LATERAL pg_catalog.aclexplode(d.defaclacl) AS x
ORDER BY creating_role, target_schema, object_type, grantee, x.privilege_type;

-- Expected:
-- * No row grants table, sequence, or schema privileges to inventory_app.
-- * No row grants table or sequence privileges to PUBLIC.
-- * Any pre-existing unrelated default-ACL rows must be reviewed separately.
-- * Built-in PostgreSQL defaults already grant nothing to PUBLIC on tables or
--   sequences; pg_default_acl lists only non-built-in default ACL overrides.

-- ============================================================================
-- B10. Sequences owned by Settings table columns, and their ACLs.
--      Expected zero rows because V1/V2 create no sequence/identity columns.
-- ============================================================================
SELECT t.relname AS settings_table,
       a.attname AS column_name,
       s.relname AS sequence_name,
       pg_catalog.pg_get_userbyid(s.relowner) AS sequence_owner,
       CASE WHEN x.grantee = 0 THEN 'PUBLIC'
            ELSE pg_catalog.pg_get_userbyid(x.grantee)
       END AS grantee,
       x.privilege_type,
       pg_catalog.has_sequence_privilege(r.oid, s.oid, 'USAGE')
           AS app_can_use,
       pg_catalog.has_sequence_privilege(r.oid, s.oid, 'SELECT')
           AS app_can_select,
       pg_catalog.has_sequence_privilege(r.oid, s.oid, 'UPDATE')
           AS app_can_update
FROM pg_catalog.pg_class AS t
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = t.relnamespace
JOIN pg_catalog.pg_depend AS d
  ON d.refclassid = 'pg_catalog.pg_class'::regclass
 AND d.refobjid = t.oid
 AND d.classid = 'pg_catalog.pg_class'::regclass
 AND d.deptype IN ('a', 'i')
JOIN pg_catalog.pg_class AS s
  ON s.oid = d.objid
 AND s.relkind = 'S'
LEFT JOIN pg_catalog.pg_attribute AS a
  ON a.attrelid = t.oid
 AND a.attnum = d.refobjsubid
CROSS JOIN pg_catalog.pg_roles AS r
CROSS JOIN LATERAL pg_catalog.aclexplode(
    COALESCE(s.relacl, pg_catalog.acldefault('s', s.relowner))
) AS x
WHERE n.nspname = 'public'
  AND t.relkind IN ('r', 'p')
  AND t.relname IN (
      'company_settings',
      'company_logo',
      'inventory_settings',
      'regional_settings',
      'user_preferences'
  )
  AND r.rolname = 'inventory_app'
ORDER BY t.relname, s.relname, grantee, x.privilege_type;

-- Expected: zero rows.
-- If any sequence appears, stop and review the schema/grant design before
-- execution. Do not add sequence grants without evidence of actual use.

-- ============================================================================
-- B11. Flyway history must remain inaccessible to inventory_app.
--      Restricted to actual table/partitioned-table relations; checks table
--      privileges including MAINTAIN, any effective column privilege,
--      ownership, and owner-role membership.
-- ============================================================================
SELECT c.relname AS history_table,
       c.relkind AS history_relkind,
       pg_catalog.pg_get_userbyid(c.relowner) AS owner,
       (c.relowner = r.oid) AS owned_by_inventory_app,
       pg_catalog.pg_has_role(r.oid, c.relowner, 'MEMBER')
           AS app_member_of_owner_role,
       pg_catalog.pg_has_role(r.oid, c.relowner, 'USAGE')
           AS app_inherits_owner_role,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'SELECT') AS can_select,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'INSERT') AS can_insert,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'UPDATE') AS can_update,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'DELETE') AS can_delete,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'TRUNCATE') AS can_truncate,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'REFERENCES') AS can_reference,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'TRIGGER') AS can_trigger,
       pg_catalog.has_table_privilege(r.oid, c.oid, 'MAINTAIN') AS can_maintain,
       pg_catalog.has_any_column_privilege(r.oid, c.oid, 'SELECT')
           AS can_select_any_column,
       pg_catalog.has_any_column_privilege(r.oid, c.oid, 'INSERT')
           AS can_insert_any_column,
       pg_catalog.has_any_column_privilege(r.oid, c.oid, 'UPDATE')
           AS can_update_any_column,
       pg_catalog.has_any_column_privilege(r.oid, c.oid, 'REFERENCES')
           AS can_reference_any_column
FROM pg_catalog.pg_class AS c
JOIN pg_catalog.pg_namespace AS n
  ON n.oid = c.relnamespace
CROSS JOIN pg_catalog.pg_roles AS r
WHERE n.nspname = 'public'
  AND c.relname = 'flyway_schema_history'
  AND c.relkind IN ('r', 'p')
  AND r.rolname = 'inventory_app';

-- Expected: one row with history_relkind in ('r', 'p');
-- owned_by_inventory_app, app_member_of_owner_role, app_inherits_owner_role,
-- and every privilege column are false.
-- A missing history table, or an incorrectly typed relation named
-- public.flyway_schema_history (anything other than relkind 'r' or 'p'),
-- produces zero rows; that is a verification failure, not proof of denial.

COMMIT;
```

Expected verification results:

- **B1:** `inventory_app` (NOINHERIT) has `rolsuper`, `rolinherit`,
  `rolcreaterole`, `rolcreatedb`, `rolreplication`, and `rolbypassrls` false and
  `rolcanlogin = true`. The `inventory_migrator` `rolcanlogin = false` expectation
  applies only after the migrator cleanup in Section 4.2 step 3 / Section 2.2. If
  B1 is run before cleanup, `inventory_migrator.rolcanlogin = true` is expected and
  is not a runtime-grant failure. After cleanup, confirm it with the post-cleanup
  check at the end of this section and the active-session check in Section 2.2.
- **B2:** exactly five rows; owner is not `inventory_app`; ownership, owner-role
  membership, and inherited owner-role usage are all false for `inventory_app`.
- **B3:** owner table ACL entries remain (including owner `MAINTAIN` on PostgreSQL 18),
  with no table-level entries for `inventory_app`, no `PUBLIC` entries, and no
  grantable entries from this proposal.
- **B4:** exactly five rows; every effective table-level privilege is false for
  `inventory_app`, including `can_maintain`.
- **B5:** effective column matrix matches the proposal: no privileges on
  `company_settings`, `company_logo`, or `inventory_settings`; only
  `SELECT (id, language)` and `UPDATE (language)` on `regional_settings`; and for
  `user_preferences`, `SELECT` and `INSERT` on all six columns with `UPDATE` only on
  `language`, `time_zone`, `date_format`, `number_format`, and `updated_at`.
- **B6:** 20 column-ACL rows, all grantee `inventory_app`, non-grantable, grantor the
  table owner, as listed in B6's comments. Any other row requires investigation.
- **B7:** `app_can_use = true` must be confirmed as an existing prerequisite;
  `app_can_create = false` and `public_can_create = false`. If `app_can_use = false`,
  stop: schema `USAGE` is independently required and is not granted by this proposal.
- **B8:** zero rows; no `PUBLIC` table or column privileges exist on the five Settings
  tables.
- **B9:** no default-ACL row grants table, sequence, or schema privileges to
  `inventory_app`, and no default-ACL row grants table or sequence privileges to
  `PUBLIC`. Review any unrelated pre-existing default-ACL rows separately.
- **B10:** zero rows; no sequence is owned by a Settings table column, and no
  Settings sequence privilege is granted.
- **B11:** exactly one row for `public.flyway_schema_history` with `history_relkind`
  in `('r', 'p')`, with ownership, owner-role membership, all table-level privileges
  including `MAINTAIN`, and all effective column-level checks false. Zero rows is a
  verification failure, not proof of denial: this includes a missing history table or
  any relation named `public.flyway_schema_history` with a relkind other than `r` or
  `p`.
- `inventory_app` has only the column privileges listed in the approved grant file and
  no direct `DELETE` on any Settings table, including `user_preferences`.
- The mandatory cascade-delete behavior for `user_preferences` is **not** verified by
  these checks; it remains a separate gate in Section 5.7.

For the dedicated `inventory_migrator` procedure only, confirm the migration login can
no longer log in after the DBA-run post-migration cleanup in Section 2.2. This is the
authoritative check for the B1 `inventory_migrator.rolcanlogin = false` expectation:

```sql
SELECT rolcanlogin
FROM pg_catalog.pg_roles
WHERE rolname = 'inventory_migrator';
```

Expected: `rolcanlogin = false`. Also confirm via the `pg_catalog.pg_stat_activity`
query in Section 2.2 that no active `inventory_migrator` sessions remain; `NOLOGIN`
alone does not terminate existing sessions. Do not apply `NOLOGIN` or expect these
checks for the DBA `postgres` procedure.

#### 5.6.1 Read-only execution procedure (PowerShell)

**Status: NOT EXECUTED.** Run this only in the separately approved execution phase.
The procedure requires PowerShell 7+ (for `ProcessStartInfo.ArgumentList`) and connects
as `inventory_app` using the existing process-scoped `SPRING_DATASOURCE_USERNAME` and
`SPRING_DATASOURCE_PASSWORD` credentials together with an independently approved
process-scoped `INVENTORY_DB_VERIFY_URL`. It does not print or expose those values and
never passes a password on the command line. It extracts only the fenced B1–B11 SQL
block between the unique Section 5.6 and Section 5.7 headings, validates the
verification URI without rewriting it, runs a same-session `inventory_app` account
assertion before B1–B11, and runs the SQL through `psql` in a child process.
`PGPASSWORD` and `PGCONNECT_TIMEOUT` are set only in the child environment, so the
parent process environment is not modified.

**Verification-only URL (mandatory):** Use a dedicated process-scoped variable,
`INVENTORY_DB_VERIFY_URL`, as the psql connection URI. The procedure must not use
`SPRING_DATASOURCE_URL` as the verification URI. `SPRING_DATASOURCE_URL` remains
exclusively the Spring Boot application datasource configuration and must never be
overwritten, normalized, or modified by this procedure. Do not copy or transform
`SPRING_DATASOURCE_URL` into `INVENTORY_DB_VERIFY_URL`; the operator must independently
obtain an approved, credential-free libpq-compatible PostgreSQL verification URL
(`postgresql://...` or `postgres://...`) from the DBA/configuration owner. The
verification URL must not contain embedded credentials or userinfo, and the wrapper
must fail closed if `INVENTORY_DB_VERIFY_URL` is missing or empty.

**Safe provisioning in the current PowerShell process:** Set `INVENTORY_DB_VERIFY_URL`
for the current PowerShell process only, without printing, echoing, logging, or placing
its value in command arguments or repository files. For example, after obtaining the
approved value from the DBA/configuration owner, the operator can enter it through a
hidden prompt:

```powershell
$secureVerifyUrl = Read-Host -Prompt 'Enter approved INVENTORY_DB_VERIFY_URL (input hidden)' -AsSecureString
$verifyUrlBstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureVerifyUrl)
try {
    $env:INVENTORY_DB_VERIFY_URL = [System.Runtime.InteropServices.Marshal]::PtrToStringBSTR($verifyUrlBstr)
} finally {
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($verifyUrlBstr)
    Remove-Variable secureVerifyUrl, verifyUrlBstr -ErrorAction SilentlyContinue
}
```

Do not use `setx`, `[Environment]::SetEnvironmentVariable(..., 'User'/'Machine')`,
PowerShell profiles, files, or command arguments to provision this URL, and avoid
persistent User/Machine environment changes. Do not print or inspect
`INVENTORY_DB_VERIFY_URL`, `SPRING_DATASOURCE_URL`, database passwords, or JWT secrets.
The wrapper itself must never print or log the verification URI.

**TLS policy requirements:** Do not weaken the application's TLS policy to make
verification work.

- pgJDBC `ssl=true` implies certificate and hostname verification equivalent to
  `sslmode=verify-full`.
- libpq `sslmode=require` encrypts the connection but does not, by itself, enforce full
  certificate-chain and hostname verification.
- Therefore `sslmode=require` must not be treated as equivalent to JDBC `ssl=true`.
- For an application using JDBC `ssl=true`, the verification URL must use an approved
  equivalent libpq configuration, normally `sslmode=verify-full`, with the correct
  trusted CA configuration.
- Do not assume that every JDBC URL can be mechanically converted to a libpq URL.
- If an equivalent TLS policy cannot be established, stop and obtain DBA/security
  approval. Do not weaken TLS to make verification work.

**Target consistency:** Before execution, the DBA/operator must confirm that
`INVENTORY_DB_VERIFY_URL` targets the same PostgreSQL server, port, and database as the
application's configured Spring datasource. Do not print either URL. Do not invent or
infer endpoint values, and do not change the application's datasource configuration.

```powershell
$ErrorActionPreference = 'Stop'

# Requires PowerShell 7+ (.NET ProcessStartInfo.ArgumentList).
# Status: NOT EXECUTED. Run only in the separately approved execution phase.

$runbook = 'C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\docs\settings-v1-dba-migration-runbook.md'
$verificationAccount = 'inventory_app'
$connectTimeoutSeconds = 15
$processTimeoutSeconds = 180
$outputWaitMs = 5000

# ---------------------------------------------------------------------------
# 1. Extract exactly the Section 5.6 B1-B11 SQL block.
# ---------------------------------------------------------------------------

# 1a. Locate the unique Section 5.6 and Section 5.7 headings. All extraction
#     searches are strictly bounded between these headings.
$lines = Get-Content -LiteralPath $runbook
$startHeading = '### 5.6 Runtime grants and least-privilege verification'
$endHeading = '### 5.7 Mandatory cascade-delete verification gate (disposable copy only)'
$headingStartMatches = @()
$headingEndMatches = @()
for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -ceq $startHeading) { $headingStartMatches += $i }
    if ($lines[$i] -ceq $endHeading) { $headingEndMatches += $i }
}
if ($headingStartMatches.Count -ne 1 -or $headingEndMatches.Count -ne 1 -or
    $headingEndMatches[0] -le $headingStartMatches[0]) {
    throw 'Section 5.6/5.7 heading boundaries are missing or ambiguous; stop.'
}
$sectionStart = $headingStartMatches[0]
$sectionEnd = $headingEndMatches[0]

# 1b. Require exactly one read-only BEGIN/COMMIT pair inside Section 5.6.
$startMarker = 'BEGIN TRANSACTION READ ONLY;'
$endMarker = 'COMMIT;'
$startMatches = @()
$endMatches = @()
for ($i = $sectionStart + 1; $i -lt $sectionEnd; $i++) {
    if ($lines[$i].Trim() -eq $startMarker) { $startMatches += $i }
    if ($lines[$i].Trim() -eq $endMarker) { $endMatches += $i }
}
if ($startMatches.Count -ne 1 -or $endMatches.Count -ne 1 -or
    $endMatches[0] -le $startMatches[0]) {
    throw 'Expected exactly one read-only BEGIN/COMMIT pair inside Section 5.6; stop.'
}
$startIndex = $startMatches[0]
$endIndex = $endMatches[0]

# 1c. Validate that the pair is exactly the fenced SQL block.
if ($startIndex -le 0 -or $endIndex + 1 -ge $lines.Count -or
    $lines[$startIndex - 1].Trim() -ne '```sql' -or
    $lines[$endIndex + 1].Trim() -ne '```') {
    throw 'Section 5.6 B1-B11 block is not bounded by the expected SQL code fences; stop.'
}
$sqlBlockLines = @($lines[$startIndex..$endIndex])
if ($sqlBlockLines.Count -lt 2) {
    throw 'Extracted Section 5.6 SQL block is empty or invalid; stop.'
}
foreach ($sqlLine in $sqlBlockLines) {
    if ($sqlLine.TrimStart().StartsWith('\')) {
        throw 'Extracted Section 5.6 SQL block contains a psql meta-command; stop.'
    }
}
$sql = $sqlBlockLines -join "`n"

# ---------------------------------------------------------------------------
# 2. Validate variables and the verification URI without printing values.
# ---------------------------------------------------------------------------

# 2a. Validate that the expected process-scoped verification and credential variables exist.
if ([string]::IsNullOrWhiteSpace($env:INVENTORY_DB_VERIFY_URL) -or
    [string]::IsNullOrWhiteSpace($env:SPRING_DATASOURCE_USERNAME) -or
    [string]::IsNullOrWhiteSpace($env:SPRING_DATASOURCE_PASSWORD)) {
    throw 'Required INVENTORY_DB_VERIFY_URL or SPRING_DATASOURCE_* credential process variables are missing; stop.'
}
if ($env:SPRING_DATASOURCE_USERNAME -cne $verificationAccount) {
    throw 'SPRING_DATASOURCE_USERNAME is not inventory_app; stop.'
}

# 2b. Use the independently approved libpq-compatible verification URI directly.
#     Do not read, copy, transform, or modify SPRING_DATASOURCE_URL; never print the URI.
$libpqUri = $env:INVENTORY_DB_VERIFY_URL
if ($libpqUri -cnotmatch '^postgres(ql)?://') {
    throw 'INVENTORY_DB_VERIFY_URL is not a libpq PostgreSQL URI; stop.'
}
if ($libpqUri -match '[\s\x00-\x1F\x7F#]') {
    throw 'INVENTORY_DB_VERIFY_URL contains whitespace, control characters, or a fragment; stop.'
}

# 2c. Reject raw URI userinfo before the path/query.
#     libpq's conninfo_uri_parse_options() scans from immediately after "://"
#     for a literal '@' until the first literal '/', without stopping at '?'.
#     This differs from the RFC authority boundary, which ends at '/', '?', or '#'.
#     Check '@' against libpq's boundary so hidden userinfo (including text
#     after '?') cannot override -U inventory_app or enter the -d argument.
$authorityStart = $libpqUri.IndexOf('://') + 3
$afterScheme = $libpqUri.Substring($authorityStart)
$firstSlash = $afterScheme.IndexOf('/')
if ($firstSlash -lt 0) {
    $libpqUserinfoCandidate = $afterScheme
} else {
    $libpqUserinfoCandidate = $afterScheme.Substring(0, $firstSlash)
}
$authorityEnd = $libpqUri.IndexOfAny('/?#'.ToCharArray(), $authorityStart)
if ($authorityEnd -lt 0) { $authorityEnd = $libpqUri.Length }
$authority = $libpqUri.Substring($authorityStart, $authorityEnd - $authorityStart)
if ([string]::IsNullOrWhiteSpace($authority) -or
    $libpqUserinfoCandidate.Contains('@')) {
    throw 'INVENTORY_DB_VERIFY_URL must not contain userinfo or embedded credentials; stop.'
}
$parsedUri = $null
if (-not [System.Uri]::TryCreate($libpqUri, [System.UriKind]::Absolute, [ref]$parsedUri) -or
    $parsedUri.Scheme -notin @('postgres', 'postgresql') -or
    -not [string]::IsNullOrEmpty($parsedUri.UserInfo)) {
    throw 'INVENTORY_DB_VERIFY_URL is not a valid credential-free PostgreSQL URL; stop.'
}

# Decode one URI component the way libpq's conninfo_uri_decode does:
# percent triplets are decoded once; malformed escapes and NUL are rejected.
function ConvertFrom-LibpqUriComponent {
    param([Parameter(Mandatory = $true)][AllowEmptyString()][string]$Value)
    if ($Value -match '[\s\x00-\x1F\x7F]') {
        throw 'URI component contains raw whitespace or control characters; stop.'
    }
    $sb = [System.Text.StringBuilder]::new()
    $i = 0
    while ($i -lt $Value.Length) {
        if ($Value[$i] -ne '%') {
            [void]$sb.Append($Value[$i])
            $i++
            continue
        }
        if ($i + 2 -ge $Value.Length -or
            $Value.Substring($i + 1, 2) -notmatch '^[0-9A-Fa-f]{2}$') {
            throw 'URI component contains an invalid percent-encoded token; stop.'
        }
        $byte = [Convert]::ToByte($Value.Substring($i + 1, 2), 16)
        if ($byte -eq 0) {
            throw 'URI component contains a forbidden NUL escape; stop.'
        }
        [void]$sb.Append([char]$byte)
        $i += 3
    }
    return $sb.ToString()
}

# Return single- and multi-decoded variants of a parameter name so encoded and
# double-encoded names are checked against the forbidden list and allowlist.
function Get-UriParameterNameLayers {
    param([Parameter(Mandatory = $true)][AllowEmptyString()][string]$RawName)
    $layers = [System.Collections.Generic.List[string]]::new()
    $current = $RawName
    for ($pass = 0; $pass -lt 6; $pass++) {
        $decoded = ConvertFrom-LibpqUriComponent -Value $current
        $layers.Add($decoded)
        if ($decoded -ceq $current) { return $layers.ToArray() }
        $current = $decoded
    }
    throw 'URI parameter name is still percent-encoded after repeated decoding; stop.'
}

# 2d. Parse the raw query string with libpq-compatible splitting and decoding.
#     Reject every parameter not in the strict allowlist; never strip or rewrite.
$forbiddenUriParameters = @(
    'user', 'password', 'passfile', 'service', 'servicefile', 'sslpassword',
    'ssl', 'options', 'host', 'hostaddr', 'port', 'dbname', 'oauth_client_secret',
    'scram_client_key', 'scram_server_key', 'sslkeylogfile', 'replication'
)
$allowedUriParameters = @(
    'sslmode', 'sslrootcert', 'sslcert', 'sslkey', 'sslcrl', 'sslcrldir',
    'sslcertmode', 'sslnegotiation', 'sslcompression', 'sslsni',
    'ssl_min_protocol_version', 'ssl_max_protocol_version',
    'channel_binding', 'gssencmode', 'requirepeer', 'require_auth',
    'connect_timeout', 'application_name', 'fallback_application_name',
    'target_session_attrs', 'load_balance_hosts',
    'keepalives', 'keepalives_idle', 'keepalives_interval', 'keepalives_count',
    'tcp_user_timeout', 'min_protocol_version', 'max_protocol_version',
    'client_encoding'
)
$queryIndex = $libpqUri.IndexOf('?')
if ($queryIndex -ge 0) {
    $rawQuery = $libpqUri.Substring($queryIndex + 1)
    if ([string]::IsNullOrEmpty($rawQuery)) {
        throw 'INVENTORY_DB_VERIFY_URL has an empty query string; stop.'
    }
    $seenParameters = [System.Collections.Generic.HashSet[string]]::new(
        [System.StringComparer]::Ordinal)
    foreach ($pair in $rawQuery.Split('&')) {
        if ([string]::IsNullOrEmpty($pair)) {
            throw 'INVENTORY_DB_VERIFY_URL has an empty or ambiguous query parameter; stop.'
        }
        $equalsIndex = $pair.IndexOf('=')
        if ($equalsIndex -le 0 -or $pair.IndexOf('=', $equalsIndex + 1) -ge 0) {
            throw 'INVENTORY_DB_VERIFY_URL has a malformed query parameter; stop.'
        }
        $rawName = $pair.Substring(0, $equalsIndex)
        $rawValue = $pair.Substring($equalsIndex + 1)
        $nameLayers = @(Get-UriParameterNameLayers -RawName $rawName)
        foreach ($layer in $nameLayers) {
            if ([string]::IsNullOrEmpty($layer)) {
                throw 'INVENTORY_DB_VERIFY_URL has an empty parameter name; stop.'
            }
            if ($layer -ceq 'ssl') {
                throw 'INVENTORY_DB_VERIFY_URL uses JDBC ssl, which is not accepted by this libpq verification wrapper; obtain an approved libpq-compatible URL with explicit sslmode; stop.'
            }
            if ($forbiddenUriParameters -ccontains $layer) {
                throw 'INVENTORY_DB_VERIFY_URL contains a disallowed credential, identity, host, or session parameter; stop.'
            }
        }
        $libpqName = $nameLayers[0]
        if ($libpqName -cnotin $allowedUriParameters) {
            throw 'INVENTORY_DB_VERIFY_URL contains an unsupported or ambiguous connection parameter; stop.'
        }
        if (-not $seenParameters.Add($libpqName)) {
            throw 'INVENTORY_DB_VERIFY_URL contains a duplicate connection parameter; stop.'
        }
        $libpqValue = ConvertFrom-LibpqUriComponent -Value $rawValue
        if ($libpqName -ceq 'connect_timeout') {
            if ($libpqValue -notmatch '^[0-9]{1,3}$') {
                throw 'INVENTORY_DB_VERIFY_URL connect_timeout must be an integer from 1 to 15 seconds; stop.'
            }
            $parsedTimeout = [int]$libpqValue
            if ($parsedTimeout -lt 1 -or $parsedTimeout -gt $connectTimeoutSeconds) {
                throw 'INVENTORY_DB_VERIFY_URL connect_timeout must be an integer from 1 to 15 seconds; stop.'
            }
        }
    }
}

# ---------------------------------------------------------------------------
# 3. Run psql as a child process with a same-session account preflight.
# ---------------------------------------------------------------------------

# The preflight runs first in the same psql session. ON_ERROR_STOP=1 aborts
# before B1-B11 if either the effective or session account is not inventory_app.
$preflightSql = @'
-- Same-session preflight: abort before B1-B11 unless connected as inventory_app.
SELECT 1 / CASE
         WHEN current_user = 'inventory_app'
          AND session_user = 'inventory_app' THEN 1
         ELSE 0
       END AS connected_as_inventory_app;
'@
$psqlInput = $preflightSql + "`n" + $sql + "`n"

try {
    $psql = (Get-Command psql.exe -ErrorAction Stop).Source
} catch {
    throw 'psql.exe was not found on PATH; verification FAILED/INCOMPLETE.'
}
if ([string]::IsNullOrWhiteSpace($psql)) {
    throw 'psql.exe path could not be resolved; verification FAILED/INCOMPLETE.'
}

$psi = [System.Diagnostics.ProcessStartInfo]::new()
$psi.FileName = $psql
$psi.UseShellExecute = $false
$psi.RedirectStandardInput = $true
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true
# These variables exist only in the child environment; the parent is unchanged.
$psi.EnvironmentVariables['PGPASSWORD'] = $env:SPRING_DATASOURCE_PASSWORD
$psi.EnvironmentVariables['PGCONNECT_TIMEOUT'] = $connectTimeoutSeconds.ToString([System.Globalization.CultureInfo]::InvariantCulture)

# Use ArgumentList so .NET performs argument quoting; no password or credential
# is ever placed in process arguments.
foreach ($arg in @(
    '-X', '-w', '-v', 'ON_ERROR_STOP=1', '-P', 'pager=off',
    '-U', $verificationAccount, '-d', $libpqUri
)) {
    $psi.ArgumentList.Add($arg)
}

$proc = [System.Diagnostics.Process]::new()
$proc.StartInfo = $psi
try {
    [void]$proc.Start()
} catch {
    throw 'psql.exe could not be started; verification FAILED/INCOMPLETE.'
}

$outTask = $proc.StandardOutput.ReadToEndAsync()
$errTask = $proc.StandardError.ReadToEndAsync()
$stdinTask = $null
$stdinClosed = $false
$timedOut = $false
$stopwatch = [System.Diagnostics.Stopwatch]::StartNew()

try {
    try {
        $stdinTask = $proc.StandardInput.WriteAsync($psqlInput)
    } catch {
        throw 'Failed to send SQL input to psql; verification FAILED/INCOMPLETE.'
    }
    while (-not $proc.HasExited) {
        if (-not $stdinClosed -and $stdinTask.IsCompleted) {
            try { $proc.StandardInput.Close() } catch { }
            $stdinClosed = $true
        }
        $remainingMs = [int]($processTimeoutSeconds * 1000 - $stopwatch.ElapsedMilliseconds)
        if ($remainingMs -le 0) {
            $timedOut = $true
            break
        }
        [void]$proc.WaitForExit([Math]::Min($remainingMs, 250))
    }
} finally {
    if ($timedOut -or -not $proc.HasExited) {
        try { $proc.Kill($true) } catch {
            try { $proc.Kill() } catch { }
        }
        try { [void]$proc.WaitForExit(5000) } catch { }
    }
    if (-not $stdinClosed) {
        try { $proc.StandardInput.Close() } catch { }
        $stdinClosed = $true
    }
}

# Collect any available output with bounded waits; partial output is never a pass.
if ($null -ne $stdinTask) {
    try { [void]$stdinTask.Wait($outputWaitMs) } catch { }
}
$outCompleted = $false
$errCompleted = $false
try { $outCompleted = $outTask.Wait($outputWaitMs) } catch { }
try { $errCompleted = $errTask.Wait($outputWaitMs) } catch { }
$stdout = ''
$stderr = ''
if ($outCompleted -and $outTask.Status -eq [System.Threading.Tasks.TaskStatus]::RanToCompletion) {
    $stdout = $outTask.Result
}
if ($errCompleted -and $errTask.Status -eq [System.Threading.Tasks.TaskStatus]::RanToCompletion) {
    $stderr = $errTask.Result
}
if ($stderr) { [Console]::Error.Write($stderr) }
if ($stdout) { [Console]::Out.Write($stdout) }

if ($timedOut) {
    throw "psql did not finish within $processTimeoutSeconds seconds; verification FAILED/INCOMPLETE. Partial output above is not a pass."
}
if (-not $outCompleted -or -not $errCompleted) {
    throw 'psql exited but its output could not be collected completely; verification FAILED/INCOMPLETE.'
}
$exitCode = $null
try {
    $exitCode = $proc.ExitCode
} catch {
    throw 'psql exit status could not be read; verification FAILED/INCOMPLETE.'
}
if ($exitCode -ne 0) {
    throw "psql exited with code $exitCode; verification FAILED/INCOMPLETE."
}
if ($null -ne $stdinTask -and
    $stdinTask.Status -ne [System.Threading.Tasks.TaskStatus]::RanToCompletion) {
    throw 'SQL input was not delivered completely to psql; verification FAILED/INCOMPLETE.'
}
```

Execution rules:

- Run the wrapper only after Section 5.6's prerequisite (grant file separately
  approved and applied) is met and the execution phase is approved. Run it in
  PowerShell 7+ because `ProcessStartInfo.ArgumentList` is required.
- The wrapper extracts only the fenced B1–B11 SQL block bounded by the unique
  Section 5.6 and Section 5.7 headings. Ambiguous headings, a missing or duplicate
  `BEGIN`/`COMMIT`, invalid fences, or a psql meta-command abort before `psql`
  starts.
- The wrapper reads `INVENTORY_DB_VERIFY_URL` as the psql connection URI and never
  reads, overwrites, normalizes, or modifies `SPRING_DATASOURCE_URL`. Supply
  `INVENTORY_DB_VERIFY_URL` only in the current PowerShell process as described
  above, confirm it targets the same PostgreSQL server, port, and database as the
  application datasource and preserves the approved TLS policy, and never print
  either URL.
- The wrapper rejects raw userinfo (including encoded/double-encoded parameter
  names), `user`, `password`, `passfile`, `service`, `servicefile`, `sslpassword`,
  JDBC `ssl` (an approved libpq-compatible verification URL with explicit `sslmode`
  and equivalent TLS policy is required), `options`, target overrides (`host`,
  `hostaddr`, `port`, `dbname`), and every parameter outside the strict allowlist.
  It never strips or rewrites parameters.
- The same-session preflight runs before B1–B11 and aborts through
  `ON_ERROR_STOP=1` unless both `current_user` and `session_user` are
  `inventory_app`.
- `-X` ignores any user `.psqlrc`; `-w` prevents a password prompt;
  `-v ON_ERROR_STOP=1` makes any SQL or connection error a non-zero exit; `-P
  pager=off` disables the pager; partial output must not be interpreted as a pass.
- The connection timeout is 15 seconds via child-only `PGCONNECT_TIMEOUT`; any URI
  `connect_timeout` must be an integer from 1 to 15. The process timeout is 180
  seconds. On timeout the child is terminated, any collected output is reported,
  and verification is FAILED/INCOMPLETE.
- If the wrapper or `psql` rejects `INVENTORY_DB_VERIFY_URL` because it contains
  JDBC-only, unsupported, or unsafe parameters, stop. Obtain a separately approved
  libpq-compatible verification URL with equivalent TLS policy; do not strip or
  rewrite safety parameters ad hoc.
- Review each B1–B11 result against the expected results above. Any deviation, error,
  timeout, or non-zero exit is a failed or incomplete verification. DBA involvement
  is limited to separately approved remediation if a check fails; do not switch the
  verification connection to `postgres`, the table-owner account, or
  `inventory_migrator`.

### 5.7 Mandatory cascade-delete verification gate (disposable copy only)

**Status: NOT EXECUTED / NOT COMPLETE.** Documentation updates do not satisfy this
gate.

This is a mandatory pre-production gate. Run it **only on a disposable database copy**
restored from backup with the approved migration and runtime grants applied. Do **not**
run this test against the real database.

Procedure:

1. On the disposable copy, prepare test data using a dedicated test user and at least
   one unrelated control user that also has a `user_preferences` row:
   - create or identify an `app_users` row intended for deletion;
   - ensure that test user has a `public.user_preferences` row;
   - identify unrelated users and their existing `public.user_preferences` rows.
2. Record the test user ID, the control user IDs, and the control preference values
   before deletion.
3. Connect to the disposable copy as `inventory_app` (not as the migration
   administrator).
4. As `inventory_app`, delete that test `app_users` row, for example:

   ```sql
   -- Disposable copy only. Replace <test_user_id> with the prepared test user ID.
   DELETE FROM public.app_users
   WHERE id = <test_user_id>;
   ```

   If `inventory_app` lacks `DELETE` privilege on `app_users` on the disposable copy,
   record the gate as blocked/failed and stop. Do **not** grant `DELETE` on
   `user_preferences` to make this test pass; a separate grants/design correction
   must be approved first.
5. Verify the deletion succeeded and that the test user's
   `public.user_preferences` row was removed by the `ON DELETE CASCADE` foreign key.
   One acceptable check is:

   ```sql
   SELECT count(*) AS remaining_test_preferences
   FROM public.user_preferences
   WHERE user_id = <test_user_id>;
   ```

   Expected: `0`.
6. Verify that unrelated users and their `user_preferences` rows remain unchanged
   (same rows and values as recorded in step 2).
7. Record the result (pass/fail, database copy identifier, date/time, operator, and
   evidence). Retain the record with the DBA migration evidence.

If the cascade delete fails or is denied, **stop**. Do not proceed to production
execution and do not silently grant `DELETE` on `user_preferences`. A separately
approved grants/design correction is required before re-running this gate.

### 5.8 V2 language constraint and data verification

#### 5.8.1 Read-only verification on the migrated database

Confirm both constraints now allow exactly `EN`, `TR`, `FR`, and `AR`, with `NULL`
allowed only on `user_preferences`:

```sql
SELECT c.relname AS table_name,
       con.conname,
       pg_catalog.pg_get_constraintdef(con.oid) AS definition
FROM pg_catalog.pg_constraint AS con
JOIN pg_catalog.pg_class AS c ON c.oid = con.conrelid
JOIN pg_catalog.pg_namespace AS n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND con.conname IN (
      'ck_regional_settings_language',
      'ck_user_preferences_language'
  )
ORDER BY c.relname, con.conname;
```

Expected:
- `ck_regional_settings_language`: language must be one of `EN`, `TR`, `FR`, `AR`.
- `ck_user_preferences_language`: `language IS NULL` or one of `EN`, `TR`, `FR`, `AR`.

Confirm the column definitions and defaults are unchanged:

```sql
SELECT table_name, column_name, data_type, character_maximum_length,
       column_default, is_nullable
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name IN ('regional_settings', 'user_preferences')
  AND column_name = 'language'
ORDER BY table_name;
```

Expected:
- `regional_settings.language`: `character varying(8)`, `NOT NULL`, default `EN`.
- `user_preferences.language`: `character varying(8)`, nullable, no default (`NULL`
  remains the inheritance marker).

Confirm all unrelated constraints on both tables are unchanged by comparing the full
constraint listing from Section 5.2 with the pre-migration capture from Section 3.1;
only the definitions of `ck_regional_settings_language` and
`ck_user_preferences_language` may differ. The column length, nullability, defaults,
table ownership, and all other tables remain unchanged.

Confirm the pre-V2 data baseline from Section 3.1 is preserved:

```sql
SELECT id, language FROM public.regional_settings ORDER BY id;

SELECT user_id, language, time_zone, date_format, number_format, updated_at
FROM public.user_preferences
ORDER BY user_id;

SELECT count(*) AS user_preference_rows FROM public.user_preferences;
```

Expected:
- Row counts match the pre-V2 snapshot.
- All pre-existing rows and non-language values are identical.
- Existing `regional_settings.language` remains `EN` if it was `EN` before V2.
- Every `user_preferences.language` value remains unchanged, including existing `NULL`
  rows that represent inheritance.

#### 5.8.2 Accepted values and NULL inheritance verification (disposable copy only)

Run the write checks below **only on the disposable database copy** restored for this
rehearsal, never on the target database. Use a dedicated disposable test user in
`app_users` for `user_preferences` (the `user_id` foreign key must reference an existing
user) and a disposable-copy DBA/migration account. Roll back the transaction so no test
data remains. Replace `<test_user_id>` with that prepared test user's ID; do not use a
real user unless the DBA approves the disposable-copy data setup.

```sql
BEGIN;

-- All four accepted values on the company default column.
UPDATE public.regional_settings SET language = 'EN' WHERE id = 1;
UPDATE public.regional_settings SET language = 'TR' WHERE id = 1;
UPDATE public.regional_settings SET language = 'FR' WHERE id = 1;
UPDATE public.regional_settings SET language = 'AR' WHERE id = 1;

-- All four accepted values on the personal override column.
INSERT INTO public.user_preferences (user_id, language)
VALUES (<test_user_id>, 'EN')
ON CONFLICT (user_id) DO UPDATE SET language = EXCLUDED.language;
UPDATE public.user_preferences SET language = 'TR' WHERE user_id = <test_user_id>;
UPDATE public.user_preferences SET language = 'FR' WHERE user_id = <test_user_id>;
UPDATE public.user_preferences SET language = 'AR' WHERE user_id = <test_user_id>;

-- NULL remains accepted and is stored as the inheritance marker.
UPDATE public.user_preferences SET language = NULL WHERE user_id = <test_user_id>;
SELECT user_id, language IS NULL AS language_inherited
FROM public.user_preferences
WHERE user_id = <test_user_id>;

-- Undo all test changes; the disposable copy should return to its prior state.
ROLLBACK;
```

Expected:
- Each of the four `UPDATE` statements for `EN`, `TR`, `FR`, and `AR` succeeds on both
  `regional_settings.language` and `user_preferences.language`.
- The `NULL` update succeeds and the verification query returns
  `language_inherited = true` for the test user.
- `ROLLBACK` completes and the test user's preference row and
  `regional_settings.language` are restored to their pre-test values (verify with the
  read-only queries above; if the test user had no preference row before the test,
  confirm no row remains for that user).

The database only preserves the nullable `NULL` marker; resolving `NULL` to the company
default language is application behavior outside this migration.

Also confirm on the disposable copy that unsupported values are still rejected, for
example by running a separate transaction and rolling it back when the expected error
occurs:

```sql
BEGIN;
UPDATE public.regional_settings SET language = 'DE' WHERE id = 1;
-- Expected: check-constraint violation; run ROLLBACK after the expected error.
ROLLBACK;
```

Do not leave the disposable copy or target database with rejected or test data. No
grant changes are needed for V2; confirm the Section 5.6 least-privilege results remain
unchanged.

## 6. Rollback procedure

Rollback is a separate DBA action and must first be tested on a disposable database
copy restored from the backup. Do not test rollback on the target database.

### 6.1 Disposable-copy test

1. Restore the pre-migration backup into a disposable database.
2. Apply the approved migration and grants if verifying the full cycle.
3. Simulate rollback with application services stopped.
4. Execute the V1 rollback SQL in Section 6.2 as the migration administrator/table
   owner.
5. Confirm all five Settings tables are gone, existing business tables and data are
   intact, and Flyway baseline/history is in the expected state.
6. Re-run migration once afterward to confirm the migration can be reapplied.

For a **V2-only rollback rehearsal**, restore the pre-V2 backup (V1 applied) into a
disposable database, stop or revert any application code that writes `TR` or `AR`,
confirm no `TR`/`AR` values exist in either language column, execute the rollback SQL
in Section 6.3 as the current table owner, and verify both constraints again restrict
values to `EN`/`FR` (with `NULL` still allowed on `user_preferences`). Then re-run the
approved V2 migration once on the disposable copy to confirm it can be reapplied. Do
not run rollback rehearsals against the target database.

### 6.2 Rollback SQL — V1 Settings rollback (all five tables)

Only use after reverting/stopping any application code that depends on Settings.
Do not drop or alter any existing business table or `app_users`.

```sql
BEGIN;

DROP TABLE IF EXISTS public.user_preferences;
DROP TABLE IF EXISTS public.company_logo;
DROP TABLE IF EXISTS public.inventory_settings;
DROP TABLE IF EXISTS public.regional_settings;
DROP TABLE IF EXISTS public.company_settings;

-- Only when rolling back the Settings V1 migration as the latest migration,
-- with no later migrations present, remove its history entry so a later
-- approved re-application can run. Do not do this if later migrations exist.
DELETE FROM public.flyway_schema_history
WHERE version = '1';

COMMIT;
```

The rollback SQL drops only the five Settings tables. It does not drop, truncate, or
alter any existing business table or `public.app_users`.

Rollback SQL is intentionally not part of the forward migration. Dropping the new
tables discards Settings data only. If rollback must restore all pre-migration state
and Flyway history integrity is uncertain, restore the full pre-migration backup
using the DBA restore procedure instead. Never drop `flyway_schema_history` itself as
part of a routine Settings rollback.

If V2 is applied, rolling back V1 also removes V2's constraints along with the tables.
Handle any version `2` history row only per Section 6.3 first, and remove the version
`1` history row only when no later migration remains in history. For a V2-only rollback,
use Section 6.3 instead of this full Settings rollback.

### 6.3 Rollback SQL — V2 language constraints only

Only use after stopping or reverting application code that writes `TR` or `AR`, and
only when no row in `regional_settings` or `user_preferences` has a language value
outside the old `EN`/`FR`/`NULL` set. Narrowing the constraints does not rewrite data:
if any `TR` or `AR` value remains, `ADD CONSTRAINT` fails and the transaction rolls
back. Do not silently change user preferences to force rollback; restore the pre-V2
backup under the DBA restore procedure or obtain a separately approved data-remediation
plan instead.

Test on a disposable copy first (Section 6.1). Execute as the migration
administrator/table owner:

```sql
BEGIN;

ALTER TABLE public.user_preferences
    DROP CONSTRAINT ck_user_preferences_language;

ALTER TABLE public.user_preferences
    ADD CONSTRAINT ck_user_preferences_language
    CHECK (language IS NULL OR language IN ('EN', 'FR'));

ALTER TABLE public.regional_settings
    DROP CONSTRAINT ck_regional_settings_language;

ALTER TABLE public.regional_settings
    ADD CONSTRAINT ck_regional_settings_language
    CHECK (language IN ('EN', 'FR'));

-- Only when V2 is the latest applied migration, no later migrations exist, and
-- this rollback is the approved action: remove its history entry so a later
-- approved re-application can run. Do not delete history rows for earlier or
-- later migrations here.
DELETE FROM public.flyway_schema_history
WHERE version = '2';

COMMIT;
```

Afterward verify the constraints in Section 3.1 are restored, existing rows are
unchanged, and the Flyway history is in the expected state. If history integrity is
uncertain or any `TR`/`AR` data exists, restore the full pre-V2 backup instead. Never
drop `flyway_schema_history` as part of a routine rollback.

## 7. Final execution checklist

- [ ] Separate M1/V1 SQL execution phase explicitly approved. V2 is not part of M1;
      V2 phase requires a separately approved later execution window.
- [ ] Full backup completed, checksummed, and restore-tested on disposable copy (for V1,
      and fresh pre-V2 backup before V2).
- [ ] Migration path chosen: dedicated `inventory_migrator` login or DBA `postgres`;
      credentials supplied outside application configuration and repository.
- [ ] Credential hygiene verified: `FLYWAY_URL` is credential-free; `FLYWAY_PASSWORD`
      was injected through the approved process-scoped secret mechanism; no password is
      present in command arguments, scripts, reports, or logs; no secret value was
      printed during validation.
- [ ] If dedicated `inventory_migrator` for V1: temporary `CONNECT`, schema `USAGE`/`CREATE`,
      and column-level `REFERENCES (id)` on `public.app_users` approved and applied.
- [ ] For V2 as dedicated `inventory_migrator`: existing table ownership confirmed; only
      separately approved login/connect/schema-usage access restored for the V2 window;
      no schema `CREATE` or `REFERENCES (id)` grant added for V2.
- [ ] If DBA `postgres`: no temporary `GRANT` or `REVOKE` statements applied to
      `postgres`.
- [ ] Flyway CLI/external runner configured at `C:\Tools\flyway-13.15.0\flyway.cmd`
      with migration location
      `C:\Users\Dr Oumaima\IdeaProjects\InventoryManagementSystem\src\main\resources\db\migration`;
      application startup migration disabled.
- [ ] Existing schema baseline at version `0` confirmed once (not re-baselined for V2).
- [ ] V1 pre-migration verification completed (Section 3.0): five Settings tables absent,
      baseline row counts captured.
- [ ] `V1__settings_v1.sql` applied successfully in M1 using `-target=1`; M1 verified
      with V2 still pending.
- [ ] V2 pre-migration verification completed only in the separately approved later V2
      window (Section 3.1): fresh pre-V2 backup and restore/rollback rehearsal recorded,
      V1 applied and owned by the migration administrator, old language constraints and
      column attributes captured, existing language values limited to `EN`/`FR` (and
      `NULL` on `user_preferences`), pre-V2 data baseline captured.
- [ ] `V2__add_tr_ar_language_support.sql` applied successfully only via the separately
      approved external Flyway V2 runner using `-target=2`; never applied during M1.
- [ ] Ownership, columns, defaults, constraints, seeds, and history verified, including
      the V1 verification in Section 5 and, only after the separate V2 window, the V2
      verification in Section 5.8.
- [ ] V2 accepted values `EN`, `TR`, `FR`, `AR` and `NULL` inheritance verified on a
      disposable copy only (Section 5.8.2), with test data rolled back and existing data
      unchanged.
- [ ] `docs/settings-v1-runtime-grants.sql` applied by migration administrator (as
      before; V2 does not modify or re-require this grant file; no additional grants).
- [ ] `inventory_app` least privileges verified using Section 5.6:
      - [ ] no table-level privileges on any of the five Settings tables, including
            `SELECT`, `INSERT`, `UPDATE`, `DELETE`, `TRUNCATE`, `REFERENCES`, `TRIGGER`,
            and `MAINTAIN`;
      - [ ] column-level `SELECT` only on `regional_settings(id, language)`;
      - [ ] column-level `UPDATE` only on `regional_settings(language)`;
      - [ ] column-level `SELECT` and `INSERT` on all six `user_preferences` columns;
      - [ ] column-level `UPDATE` only on `user_preferences(language, time_zone,
            date_format, number_format, updated_at)`, never on `user_id`;
      - [ ] no direct `DELETE` on any Settings table, including `user_preferences`;
      - [ ] no ownership of any Settings table and no `CREATE` privilege on `public`;
      - [ ] schema `USAGE` on `public` confirmed as an existing prerequisite;
      - [ ] no access to `flyway_schema_history`, including table-level `MAINTAIN`,
            any-column privileges, and owner-role membership;
      - [ ] no unexpected `PUBLIC`, default, or sequence privileges.
- [ ] Mandatory cascade-delete verification gate (Section 5.7; **NOT YET EXECUTED**)
      passed on a disposable copy: deleting an `app_users` row as `inventory_app`
      removed its `user_preferences` row via `ON DELETE CASCADE`, unrelated
      users/preferences were unchanged, and the result was recorded. No `DELETE` grant
      on `user_preferences` was added.
- [ ] If dedicated `inventory_migrator`: DBA/superuser or authorized grantor revoked
      schema `CREATE` and column-level `REFERENCES (id)`, ran
      `ALTER ROLE inventory_migrator NOLOGIN;`, and verified no active
      `inventory_migrator` sessions remain (repeat after any V2 window; no additional
      schema `CREATE` or `REFERENCES` grant is needed for V2).
- [ ] If DBA `postgres`: `postgres` login state unchanged; `NOLOGIN` never applied.
- [ ] Before/after row counts unchanged for `app_users` and all nine existing business
      tables: `categories`, `customers`, `products`, `purchase_items`, `purchases`,
      `sale_items`, `sales`, `stock_movements`, `suppliers`; V2 preserves
      `regional_settings` and `user_preferences` data (including existing `NULL`
      inheritance rows).
- [ ] Application starts with `spring.jpa.hibernate.ddl-auto=validate`.
- [ ] Rollback procedure tested on a disposable copy (including V2 constraint-only
      rollback in Section 6.3 when V2 is applied).

**Stop after preparation. Do not execute this runbook until the DBA execution phase
is explicitly approved.**
