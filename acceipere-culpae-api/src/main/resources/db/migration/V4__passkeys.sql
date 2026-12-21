-- Passkeys: many per account. Only public material is stored.
ALTER TABLE app_user ADD COLUMN webauthn_user_handle character varying(64);
ALTER TABLE app_user ADD CONSTRAINT app_user_webauthn_user_handle_key UNIQUE (webauthn_user_handle);

CREATE TABLE passkey_credential (
    id uuid NOT NULL,
    user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    credential_id character varying(1400) NOT NULL,
    attested_credential_data bytea NOT NULL,
    sign_count bigint NOT NULL,
    transports character varying(200),
    uv_initialized boolean NOT NULL,
    backup_eligible boolean NOT NULL,
    backup_state boolean NOT NULL,
    label character varying(60) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    last_used_at timestamp(6) with time zone,
    CONSTRAINT passkey_credential_pkey PRIMARY KEY (id),
    CONSTRAINT passkey_credential_credential_id_key UNIQUE (credential_id)
);
CREATE INDEX idx_passkey_user ON passkey_credential (user_id);

DO $$
DECLARE
    app_role text := '${app_db_role}';
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON passkey_credential TO %I', app_role);
    END IF;
END $$;
