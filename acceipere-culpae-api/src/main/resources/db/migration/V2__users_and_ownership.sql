-- Accounts, and an owner (user_id) on every row of user data.
--
-- Rows saved before accounts existed have no owner, so they are cleared:
-- every transaction, breakdown total and audit entry is deleted (the owner
-- decided this on 2026-12-21 rather than assigning them to an account).
-- Back up first if you want to keep a copy: pg_dump -U postgres expenses > backup.sql

CREATE TABLE app_user (
    id uuid NOT NULL,
    email character varying(254) NOT NULL,
    email_verified_at timestamp(6) with time zone,
    password_hash character varying(255),
    created_at timestamp(6) with time zone NOT NULL,
    disabled_at timestamp(6) with time zone,
    CONSTRAINT app_user_pkey PRIMARY KEY (id),
    CONSTRAINT app_user_email_key UNIQUE (email),
    CONSTRAINT app_user_email_lower CHECK (email = lower(email))
);

CREATE TABLE email_token (
    id uuid NOT NULL,
    user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash character varying(64) NOT NULL,
    purpose character varying(32) NOT NULL,
    pending_password_hash character varying(255),
    created_at timestamp(6) with time zone NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    used_at timestamp(6) with time zone,
    CONSTRAINT email_token_pkey PRIMARY KEY (id),
    CONSTRAINT email_token_token_hash_key UNIQUE (token_hash),
    CONSTRAINT email_token_purpose_check CHECK (purpose IN ('VERIFY_EMAIL'))
);
CREATE INDEX idx_email_token_user ON email_token (user_id);

-- Databases made before the switch to sequence ids may not have it yet.
CREATE SEQUENCE IF NOT EXISTS transaction_seq START WITH 1 INCREMENT BY 50;

-- Clear the ownerless rows. The old breakdown and audit tables are dropped and
-- recreated below with an owner column and the new key.
DELETE FROM transaction;
DROP TABLE breakdowns_audit;
DROP TABLE breakdowns;

ALTER TABLE transaction ADD COLUMN user_id uuid NOT NULL REFERENCES app_user (id);
DROP INDEX IF EXISTS idx_transaction_date;
CREATE INDEX idx_transaction_user_date ON transaction (user_id, date);

CREATE TABLE breakdowns (
    user_id uuid NOT NULL REFERENCES app_user (id),
    key character varying(255) NOT NULL,
    type character varying(255) NOT NULL,
    average numeric(38,2),
    occurrence integer,
    total numeric(38,2),
    CONSTRAINT breakdowns_type_check CHECK (type IN ('CATEGORY', 'DESCRIPTION', 'MONTHLY', 'SOURCE')),
    CONSTRAINT breakdowns_pkey PRIMARY KEY (user_id, key, type)
);

CREATE TABLE breakdowns_audit (
    audit_id character varying(255) NOT NULL,
    user_id uuid NOT NULL REFERENCES app_user (id),
    action character varying(255),
    average numeric(38,2),
    change_id character varying(255),
    created_at timestamp(6) with time zone,
    key character varying(255),
    occurrence integer,
    total numeric(38,2),
    transaction_id bigint,
    type character varying(255),
    CONSTRAINT breakdowns_audit_action_check CHECK (action IN ('ADD', 'UPDATE', 'DELETE')),
    CONSTRAINT breakdowns_audit_type_check CHECK (type IN ('CATEGORY', 'DESCRIPTION', 'MONTHLY', 'SOURCE')),
    CONSTRAINT breakdowns_audit_pkey PRIMARY KEY (audit_id)
);
CREATE INDEX idx_audit_user_txn ON breakdowns_audit (user_id, transaction_id);
CREATE INDEX idx_audit_user_created ON breakdowns_audit (user_id, created_at);
