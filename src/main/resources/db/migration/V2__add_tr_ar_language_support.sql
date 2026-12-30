-- Settings V2 migration: add Turkish and Arabic language support.
-- Widen only the language CHECK constraints on the two Settings V1 tables.
-- Existing defaults, column lengths, nullability, table structures, unrelated
-- constraints, and data are preserved. No data is modified or backfilled.
-- This file is prepared for DBA-controlled execution; it must not be run by
-- inventory_app or automatically at application startup.
-- Execute only after V1__settings_v1.sql has completed successfully.

ALTER TABLE public.regional_settings
    DROP CONSTRAINT ck_regional_settings_language;

ALTER TABLE public.regional_settings
    ADD CONSTRAINT ck_regional_settings_language
    CHECK (language IN ('EN', 'TR', 'FR', 'AR'));

ALTER TABLE public.user_preferences
    DROP CONSTRAINT ck_user_preferences_language;

ALTER TABLE public.user_preferences
    ADD CONSTRAINT ck_user_preferences_language
    CHECK (language IS NULL OR language IN ('EN', 'TR', 'FR', 'AR'));
