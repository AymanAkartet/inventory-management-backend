-- Settings V1 migration.
-- Creates exactly five new application tables and seeds three singleton rows.
-- Does not alter existing business tables, app_users structure, or existing data.
-- This file is prepared for DBA-controlled execution; it must not be run by
-- inventory_app or automatically at application startup.

CREATE TABLE public.company_settings (
    id SMALLINT PRIMARY KEY DEFAULT 1,
    company_name VARCHAR(160) NOT NULL DEFAULT '',
    address VARCHAR(500) NOT NULL DEFAULT '',
    phone VARCHAR(40) NOT NULL DEFAULT '',
    business_email VARCHAR(254) NOT NULL DEFAULT '',
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT,
    CONSTRAINT ck_company_settings_singleton CHECK (id = 1),
    CONSTRAINT fk_company_settings_updated_by
        FOREIGN KEY (updated_by) REFERENCES public.app_users (id) ON DELETE SET NULL
);

CREATE TABLE public.company_logo (
    company_settings_id SMALLINT PRIMARY KEY,
    content_type VARCHAR(32) NOT NULL,
    size_bytes INTEGER NOT NULL,
    logo_data BYTEA NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT,
    CONSTRAINT fk_company_logo_settings
        FOREIGN KEY (company_settings_id)
        REFERENCES public.company_settings (id) ON DELETE CASCADE,
    CONSTRAINT fk_company_logo_updated_by
        FOREIGN KEY (updated_by) REFERENCES public.app_users (id) ON DELETE SET NULL,
    CONSTRAINT ck_company_logo_content_type
        CHECK (content_type IN ('image/png', 'image/jpeg')),
    CONSTRAINT ck_company_logo_size
        CHECK (
            size_bytes BETWEEN 1 AND 1048576
            AND octet_length(logo_data) = size_bytes
        )
);

CREATE TABLE public.inventory_settings (
    id SMALLINT PRIMARY KEY DEFAULT 1,
    default_currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    default_minimum_stock INTEGER NOT NULL DEFAULT 0,
    low_stock_rule VARCHAR(16) NOT NULL DEFAULT 'AT_OR_BELOW',
    purchase_cost_policy VARCHAR(24) NOT NULL DEFAULT 'WEIGHTED_AVERAGE',
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT,
    CONSTRAINT ck_inventory_settings_singleton CHECK (id = 1),
    CONSTRAINT ck_inventory_settings_currency
        CHECK (default_currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_inventory_settings_min_stock
        CHECK (default_minimum_stock BETWEEN 0 AND 1000000),
    CONSTRAINT ck_inventory_settings_low_stock_rule
        CHECK (low_stock_rule IN ('AT_OR_BELOW', 'BELOW')),
    CONSTRAINT ck_inventory_settings_cost_policy
        CHECK (purchase_cost_policy IN ('WEIGHTED_AVERAGE', 'KEEP_CURRENT')),
    CONSTRAINT fk_inventory_settings_updated_by
        FOREIGN KEY (updated_by) REFERENCES public.app_users (id) ON DELETE SET NULL
);

CREATE TABLE public.regional_settings (
    id SMALLINT PRIMARY KEY DEFAULT 1,
    language VARCHAR(8) NOT NULL DEFAULT 'EN',
    time_zone VARCHAR(64) NOT NULL DEFAULT 'UTC',
    date_format VARCHAR(16) NOT NULL DEFAULT 'DMY_SLASH',
    number_format VARCHAR(16) NOT NULL DEFAULT 'COMMA_DOT',
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT,
    CONSTRAINT ck_regional_settings_singleton CHECK (id = 1),
    CONSTRAINT ck_regional_settings_language
        CHECK (language IN ('EN', 'FR')),
    CONSTRAINT ck_regional_settings_time_zone
        CHECK (char_length(btrim(time_zone)) > 0),
    CONSTRAINT ck_regional_settings_date_format
        CHECK (date_format IN ('ISO', 'DMY_SLASH', 'MDY_SLASH')),
    CONSTRAINT ck_regional_settings_number_format
        CHECK (number_format IN ('COMMA_DOT', 'DOT_COMMA', 'SPACE_COMMA')),
    CONSTRAINT fk_regional_settings_updated_by
        FOREIGN KEY (updated_by) REFERENCES public.app_users (id) ON DELETE SET NULL
);

CREATE TABLE public.user_preferences (
    user_id BIGINT PRIMARY KEY,
    language VARCHAR(8),
    time_zone VARCHAR(64),
    date_format VARCHAR(16),
    number_format VARCHAR(16),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_user_preferences_user
        FOREIGN KEY (user_id) REFERENCES public.app_users (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_preferences_language
        CHECK (language IS NULL OR language IN ('EN', 'FR')),
    CONSTRAINT ck_user_preferences_time_zone
        CHECK (time_zone IS NULL OR char_length(btrim(time_zone)) > 0),
    CONSTRAINT ck_user_preferences_date_format
        CHECK (date_format IS NULL OR date_format IN ('ISO', 'DMY_SLASH', 'MDY_SLASH')),
    CONSTRAINT ck_user_preferences_number_format
        CHECK (number_format IS NULL OR number_format IN ('COMMA_DOT', 'DOT_COMMA', 'SPACE_COMMA'))
);

-- Seed singleton rows with the approved backward-compatible defaults.
-- Runtime services read and update these rows; they do not create or delete them.
INSERT INTO public.company_settings (id) VALUES (1)
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.inventory_settings (id) VALUES (1)
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.regional_settings (id) VALUES (1)
ON CONFLICT (id) DO NOTHING;
