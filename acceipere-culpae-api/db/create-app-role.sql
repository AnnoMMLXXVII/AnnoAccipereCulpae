-- One-time setup: the limited database role the API connects as.
-- Run as the database owner (for example postgres), choosing your own password:
--
--   psql -U postgres -d expenses -v app_password='choose-a-long-random-password' -f db/create-app-role.sql
--
-- The role is not a superuser, cannot bypass row-level security and owns no
-- tables, so the RLS policies always apply to it. Migrations keep running as
-- the owner (DB_OWNER_USERNAME); the app uses this role (DB_USERNAME).
-- Safe to run again: it only (re)applies the grants.

SELECT format('CREATE ROLE accipere_app LOGIN PASSWORD %L NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE',
              :'app_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'accipere_app') \gexec

SELECT format('GRANT CONNECT ON DATABASE %I TO accipere_app', current_database()) \gexec
GRANT USAGE ON SCHEMA public TO accipere_app;

-- Grants on the tables, if the migrations have already created them.
SELECT 'GRANT SELECT, INSERT, UPDATE, DELETE ON transaction, breakdowns, breakdowns_audit, email_token TO accipere_app'
WHERE to_regclass('public.email_token') IS NOT NULL \gexec
SELECT 'GRANT SELECT, INSERT, UPDATE, DELETE ON passkey_credential TO accipere_app'
WHERE to_regclass('public.passkey_credential') IS NOT NULL \gexec
SELECT 'GRANT SELECT, INSERT, UPDATE ON app_user TO accipere_app'
WHERE to_regclass('public.app_user') IS NOT NULL \gexec
SELECT 'GRANT USAGE, SELECT ON SEQUENCE transaction_seq TO accipere_app'
WHERE to_regclass('public.transaction_seq') IS NOT NULL \gexec
