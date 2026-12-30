-- ============================================================================
-- Settings V1 minimal runtime privilege proposal for inventory_app.
--
-- PROPOSAL — NOT EXECUTED.
--
-- This file is documentation/proposal only and has not been executed.
-- Execute only after explicit approval and after the approved DBA V1 migration
-- has created and seeded the five Settings tables.
-- Execute as the migration administrator/table owner, never as inventory_app.
--
-- Scope: only Settings operations evidenced by current application code:
--   * public.regional_settings
--   * public.user_preferences
--
-- Security invariants:
-- * No runtime privileges are granted on:
--       public.company_settings
--       public.company_logo
--       public.inventory_settings
-- * inventory_app never owns any Settings table.
-- * inventory_app never receives CREATE on schema public.
-- * inventory_app receives no privileges on flyway_schema_history.
-- * No GRANT ALL PRIVILEGES, no PUBLIC grants, no default privileges,
--   no schema grants, and no sequence grants are proposed.
-- * Runtime SELECT/INSERT/UPDATE privileges are column-level only.
-- * No direct DELETE privilege is proposed on any Settings table.
-- * Schema USAGE on public is a pre-existing prerequisite, not granted here;
--   verify it separately with the read-only checks in the DBA runbook.
-- * Live database ACLs, ownership, role membership, PUBLIC grants, and default
--   privileges remain unverified until the DBA runs those read-only checks.
-- ============================================================================

BEGIN;

-- Remove any earlier direct inventory_app grants on all five Settings tables
-- that were made by the executing grantor (the table owner/migration
-- administrator). This is not a grant.
--
-- Scope and grantor limitations:
-- * PostgreSQL table-level REVOKE ALL automatically revokes corresponding
--   column privileges granted by that grantor on the table, including every
--   column SELECT/INSERT/UPDATE/REFERENCES entry. On PostgreSQL 18,
--   REVOKE ALL also includes table-level MAINTAIN.
-- * A user can revoke only privileges granted directly by that user. These
--   statements do not remove grants made by an independent grantor, grants
--   to PUBLIC, or privileges obtained through role membership/inheritance.
-- * REVOKE defaults to RESTRICT. If inventory_app previously held grant
--   options and granted privileges onward, these statements can fail because
--   dependent privileges exist. Do not add CASCADE; stop and investigate
--   under separate approval.
-- * Do not add CASCADE to these statements.
REVOKE ALL PRIVILEGES ON TABLE public.company_settings
    FROM inventory_app;

REVOKE ALL PRIVILEGES ON TABLE public.company_logo
    FROM inventory_app;

REVOKE ALL PRIVILEGES ON TABLE public.inventory_settings
    FROM inventory_app;

REVOKE ALL PRIVILEGES ON TABLE public.regional_settings
    FROM inventory_app;

REVOKE ALL PRIVILEGES ON TABLE public.user_preferences
    FROM inventory_app;

-- ----------------------------------------------------------------------------
-- regional_settings: implemented company-language feature only.
--
-- The JPA entity maps only id and language.
-- SELECT (id):       entity identifier, WHERE r.id = :id, WHERE id = 1.
-- SELECT (language): entity read and company default-language resolution.
-- UPDATE (language): native UPDATE sets language only.
--
-- PESSIMISTIC_WRITE produces a locking SELECT (SELECT ... FOR UPDATE).
-- PostgreSQL requires UPDATE privilege on at least one column for that
-- locking clause; UPDATE (language) satisfies it.
-- No INSERT, DELETE, table-level privilege, or other column privilege is
-- required.
-- ----------------------------------------------------------------------------
GRANT SELECT (id, language)
ON TABLE public.regional_settings
TO inventory_app;

GRANT UPDATE (language)
ON TABLE public.regional_settings
TO inventory_app;

-- ----------------------------------------------------------------------------
-- user_preferences: implemented personal regional preferences feature only.
--
-- SELECT on all six columns:
--   * the entity query selects all six mapped columns;
--   * user_id is selected and is the ON CONFLICT conflict target;
--   * ON CONFLICT DO UPDATE reads EXCLUDED values for the five updated
--     columns.
--
-- INSERT on exactly the six columns named in the repository INSERT column list.
--
-- UPDATE on exactly the five non-key columns assigned by ON CONFLICT DO UPDATE.
-- user_id is intentionally excluded from UPDATE because it is never changed.
--
-- No table-level privilege is required when every referenced column is covered.
-- No direct DELETE is required: clearing an override sets values to NULL with
-- UPDATE.
-- ----------------------------------------------------------------------------
GRANT SELECT (
    user_id,
    language,
    time_zone,
    date_format,
    number_format,
    updated_at
)
ON TABLE public.user_preferences
TO inventory_app;

GRANT INSERT (
    user_id,
    language,
    time_zone,
    date_format,
    number_format,
    updated_at
)
ON TABLE public.user_preferences
TO inventory_app;

GRANT UPDATE (
    language,
    time_zone,
    date_format,
    number_format,
    updated_at
)
ON TABLE public.user_preferences
TO inventory_app;

COMMIT;

-- Read-only verification SQL, including role, ownership, table/column ACL,
-- effective privilege, schema, PUBLIC, default-privilege, sequence, and
-- flyway_schema_history checks, is documented in
-- docs/settings-v1-dba-migration-runbook.md, Section 5.6.
