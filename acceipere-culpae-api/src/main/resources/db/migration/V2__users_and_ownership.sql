-- Accounts, and an owner (user_id) on every row of user data.
--
-- Existing rows are given to one account whose email comes from the
-- LEGACY_OWNER_EMAIL setting. That account starts unverified with no password:
-- signing up with that address (and clicking the emailed link) claims it.
-- If there are existing rows and LEGACY_OWNER_EMAIL is empty, this migration
-- stops with an error and changes nothing.
--
-- The breakdown totals are derived data, so they are rebuilt from the
-- transactions. The old audit rows are kept, untouched, in
-- breakdowns_audit_legacy; the new ledger starts with one ADD row per
-- transaction and breakdown so it sums exactly to the rebuilt totals.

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

DO $$
DECLARE
    legacy_email text := lower(trim('${legacy_owner_email}'));
    owner_id uuid;
    max_id bigint;
BEGIN
    IF EXISTS (SELECT 1 FROM transaction) THEN
        IF legacy_email = '' THEN
            RAISE EXCEPTION 'Existing transactions need an owner: set LEGACY_OWNER_EMAIL to your sign-up email and start again';
        END IF;
        owner_id := gen_random_uuid();
        INSERT INTO app_user (id, email, created_at) VALUES (owner_id, legacy_email, now());
    END IF;

    ALTER TABLE transaction ADD COLUMN user_id uuid;
    UPDATE transaction SET user_id = owner_id;

    -- Move the id sequence past existing ids (replaces TransactionSequenceAligner).
    SELECT max(transaction_id) INTO max_id FROM transaction;
    IF max_id IS NOT NULL AND (SELECT last_value FROM transaction_seq) <= max_id THEN
        PERFORM setval('transaction_seq', max_id + 1);
    END IF;
END $$;

ALTER TABLE transaction ALTER COLUMN user_id SET NOT NULL;
ALTER TABLE transaction ADD CONSTRAINT transaction_user_fk FOREIGN KEY (user_id) REFERENCES app_user (id);
DROP INDEX IF EXISTS idx_transaction_date;
CREATE INDEX idx_transaction_user_date ON transaction (user_id, date);

-- Keep the old ledger as it was; nothing reads it.
ALTER TABLE breakdowns_audit RENAME TO breakdowns_audit_legacy;
ALTER TABLE breakdowns_audit_legacy RENAME CONSTRAINT breakdowns_audit_pkey TO breakdowns_audit_legacy_pkey;
ALTER TABLE breakdowns_audit_legacy DROP CONSTRAINT IF EXISTS breakdowns_audit_action_check;
ALTER TABLE breakdowns_audit_legacy DROP CONSTRAINT IF EXISTS breakdowns_audit_type_check;
DROP TABLE breakdowns;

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

-- Rebuild: one (key, type) per transaction and type, keys trimmed and matched
-- case-insensitively, first spelling (lowest transaction id) kept, as the app does.
CREATE TEMPORARY TABLE contributions ON COMMIT DROP AS
SELECT t.transaction_id, t.user_id, k.type, trim(k.key) AS key,
       COALESCE(t.quantity, 0) AS quantity, COALESCE(t.amount, 0) AS amount
FROM transaction t
CROSS JOIN LATERAL (VALUES
    ('CATEGORY', t.category),
    ('DESCRIPTION', t.description),
    ('SOURCE', t.source),
    ('MONTHLY', CASE WHEN t.date ~ '^\d{2}/\d{2}/\d{4}$'
                     THEN to_char(to_date(t.date, 'MM/DD/YYYY'), 'FMMONTH') END)
) AS k(type, key)
WHERE k.key IS NOT NULL AND trim(k.key) <> '';

INSERT INTO breakdowns (user_id, key, type, occurrence, total, average)
SELECT user_id,
       (array_agg(key ORDER BY transaction_id))[1],
       type,
       sum(quantity),
       round(sum(amount), 2),
       CASE WHEN sum(quantity) > 0 THEN round(sum(amount) / sum(quantity), 2) ELSE 0 END
FROM contributions
GROUP BY user_id, type, lower(key)
HAVING sum(quantity) > 0;

INSERT INTO breakdowns_audit (audit_id, user_id, action, average, change_id, created_at, key, occurrence, total,
                              transaction_id, type)
SELECT gen_random_uuid()::text, c.user_id, 'ADD',
       CASE WHEN c.quantity > 0 THEN round(c.amount / c.quantity, 2) ELSE 0 END,
       'migration-v2', now(), b.key, c.quantity, c.amount, c.transaction_id, c.type
FROM contributions c
JOIN breakdowns b ON b.user_id = c.user_id AND b.type = c.type AND lower(b.key) = lower(c.key);
