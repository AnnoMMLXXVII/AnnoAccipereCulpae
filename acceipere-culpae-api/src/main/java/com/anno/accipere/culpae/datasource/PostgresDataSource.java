package com.anno.accipere.culpae.datasource;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import com.zaxxer.hikari.HikariDataSource;

@Configuration
public class PostgresDataSource {

	@Bean
	@ConfigurationProperties("app.datasource")
	public HikariDataSource hikariDataSource() {
		return DataSourceBuilder.create().type(HikariDataSource.class).build();
	}

	/**
	 * The data source the app uses. With row-level security on (PostgreSQL), every
	 * connection handed out is first tagged with the signed-in user's id, which
	 * the database policies use to hide other users' rows.
	 */
	@Bean
	@Primary
	public DataSource dataSource(HikariDataSource hikari, @Value("${app.rls.enabled:false}") boolean rls) {
		return rls ? new UserScopedDataSource(hikari) : hikari;
	}
}
