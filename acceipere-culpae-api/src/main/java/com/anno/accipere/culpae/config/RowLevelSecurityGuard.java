package com.anno.accipere.culpae.config;

import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.zaxxer.hikari.HikariDataSource;

/**
 * Refuses to start if row-level security would silently not apply: when the
 * app connects as a superuser, a role that bypasses RLS, or the tables' owner,
 * PostgreSQL ignores the policies. Also checks the policies are switched on.
 * <p>
 * Set {@code RLS_REQUIRED=false} to only warn (not recommended).
 */
@Component
@ConditionalOnProperty(name = "app.rls.enabled", havingValue = "true")
public class RowLevelSecurityGuard implements ApplicationRunner {

	private static final Logger logger = LogManager.getLogger(RowLevelSecurityGuard.class);
	static final List<String> TABLES = List.of("transaction", "breakdowns", "breakdowns_audit");

	private final JdbcTemplate jdbc;
	private final boolean required;

	public RowLevelSecurityGuard(HikariDataSource raw, @Value("${app.rls.required:true}") boolean required) {
		this.jdbc = new JdbcTemplate(raw);
		this.required = required;
	}

	@Override
	public void run(ApplicationArguments args) {
		Boolean bypass = jdbc.queryForObject(
				"select rolsuper or rolbypassrls from pg_roles where rolname = current_user", Boolean.class);
		Integer owned = jdbc.queryForObject(
				"select count(*) from pg_class c join pg_roles r on r.oid = c.relowner "
						+ "where r.rolname = current_user and c.relname = any(?)",
				Integer.class, (Object) TABLES.toArray(String[]::new));
		Integer enabled = jdbc.queryForObject(
				"select count(*) from pg_class where relrowsecurity and relname = any(?)", Integer.class,
				(Object) TABLES.toArray(String[]::new));
		String problem = null;
		if (Boolean.TRUE.equals(bypass)) {
			problem = "the app's database user is a superuser or has BYPASSRLS";
		} else if (owned != null && owned > 0) {
			problem = "the app's database user owns the tables (use a separate owner for migrations)";
		} else if (enabled == null || enabled < TABLES.size()) {
			problem = "row-level security is not enabled on every data table";
		}
		if (problem == null) {
			logger.info("Row-level security is active for {}", TABLES);
			return;
		}
		String message = "Row-level security would not protect user data: " + problem
				+ ". See README 'Database users' to create the limited app role.";
		if (required) {
			throw new IllegalStateException(message);
		}
		logger.error(message);
	}
}
