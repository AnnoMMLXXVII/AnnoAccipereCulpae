-- Second lock: PostgreSQL only shows and accepts rows whose user_id matches
-- the app.user_id setting, which the app sets from the signed-in session on
-- every connection it uses (UserScopedDataSource). If the setting is empty, no
-- rows match.
--
-- Policies do not apply to superusers, to roles with BYPASSRLS, or to the
-- tables' owner. So the app must connect as a separate, limited role
-- (default name accipere_app, see db/create-app-role.sql), and migrations run
-- as the owner. RowLevelSecurityGuard refuses to start if that is not so.

ALTER TABLE transaction ENABLE ROW LEVEL SECURITY;
ALTER TABLE breakdowns ENABLE ROW LEVEL SECURITY;
ALTER TABLE breakdowns_audit ENABLE ROW LEVEL SECURITY;

CREATE POLICY transaction_owner ON transaction
    USING (user_id = NULLIF(current_setting('app.user_id', true), '')::uuid)
    WITH CHECK (user_id = NULLIF(current_setting('app.user_id', true), '')::uuid);
CREATE POLICY breakdowns_owner ON breakdowns
    USING (user_id = NULLIF(current_setting('app.user_id', true), '')::uuid)
    WITH CHECK (user_id = NULLIF(current_setting('app.user_id', true), '')::uuid);
CREATE POLICY breakdowns_audit_owner ON breakdowns_audit
    USING (user_id = NULLIF(current_setting('app.user_id', true), '')::uuid)
    WITH CHECK (user_id = NULLIF(current_setting('app.user_id', true), '')::uuid);

-- Least privilege for the app role, if it exists yet (db/create-app-role.sql
-- repeats these grants, so the order of setup doesn't matter).
-- No DELETE on app_user; no access to the legacy audit table or Flyway history.
DO $$
DECLARE
    app_role text := '${app_db_role}';
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = app_role) THEN
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON transaction, breakdowns, breakdowns_audit, email_token TO %I', app_role);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE ON app_user TO %I', app_role);
        EXECUTE format('GRANT USAGE, SELECT ON SEQUENCE transaction_seq TO %I', app_role);
    ELSE
        RAISE NOTICE 'Role % does not exist yet; run db/create-app-role.sql', app_role;
    END IF;
END $$;
