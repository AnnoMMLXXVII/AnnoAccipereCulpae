-- Schema as Hibernate created it before Flyway (claude/develop @ c77568e).
-- An existing database is "baselined" at version 1 (this file is skipped);
-- a new, empty database runs it.
CREATE TABLE breakdowns (
    key character varying(255) NOT NULL,
    type character varying(255) NOT NULL,
    average numeric(38,2),
    occurrence integer,
    total numeric(38,2),
    CONSTRAINT breakdowns_type_check CHECK (type IN ('CATEGORY', 'DESCRIPTION', 'MONTHLY', 'SOURCE')),
    CONSTRAINT breakdowns_pkey PRIMARY KEY (key, type)
);

CREATE TABLE breakdowns_audit (
    audit_id character varying(255) NOT NULL,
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

CREATE TABLE transaction (
    transaction_id bigint NOT NULL,
    amount numeric(38,2),
    category character varying(255),
    date character varying(255),
    description character varying(255),
    item_price numeric(38,2),
    quantity integer,
    source character varying(255),
    CONSTRAINT transaction_pkey PRIMARY KEY (transaction_id)
);

CREATE SEQUENCE transaction_seq START WITH 1 INCREMENT BY 50;

CREATE INDEX idx_transaction_date ON transaction (date);
