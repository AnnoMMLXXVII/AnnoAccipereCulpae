package com.anno.accipere.culpae.datasource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DelegatingDataSource;

import com.anno.accipere.culpae.auth.AuthenticatedUser;
import com.anno.accipere.culpae.auth.CurrentUser;

/**
 * Second lock behind the per-user queries. Each time a pooled connection is
 * handed out, it is tagged with the signed-in user's id
 * ({@code app.user_id}). PostgreSQL row-level security policies (migration V3)
 * only show and accept rows whose user_id matches the tag, so even a query
 * that forgot its user filter returns only the caller's rows.
 * <p>
 * With nobody signed in the tag is empty and the policies match no rows (fail
 * closed). The tag is set on every checkout, so a connection never keeps a
 * previous user's id.
 */
public class UserScopedDataSource extends DelegatingDataSource {

	static final String SET_USER = "select set_config('app.user_id', ?, false)";

	public UserScopedDataSource(DataSource target) {
		super(target);
	}

	@Override
	public Connection getConnection() throws SQLException {
		return tag(super.getConnection());
	}

	@Override
	public Connection getConnection(String username, String password) throws SQLException {
		return tag(super.getConnection(username, password));
	}

	private static Connection tag(Connection c) throws SQLException {
		String id = CurrentUser.find().map(AuthenticatedUser::id).map(Object::toString).orElse("");
		try (PreparedStatement ps = c.prepareStatement(SET_USER)) {
			ps.setString(1, id);
			ps.execute();
			if (!c.getAutoCommit()) {
				c.commit();
			}
			return c;
		} catch (SQLException | RuntimeException e) {
			c.close();
			throw e;
		}
	}
}
