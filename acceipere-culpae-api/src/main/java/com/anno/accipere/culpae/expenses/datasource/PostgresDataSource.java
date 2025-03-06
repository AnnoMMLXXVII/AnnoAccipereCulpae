package com.anno.accipere.culpae.expenses.datasource;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.zaxxer.hikari.HikariDataSource;

@Configuration
public class PostgresDataSource {

	@Bean
	@ConfigurationProperties("app.datasource")
	public HikariDataSource getDataSource() {
		return DataSourceBuilder.create().type(HikariDataSource.class).build();
	}

}
