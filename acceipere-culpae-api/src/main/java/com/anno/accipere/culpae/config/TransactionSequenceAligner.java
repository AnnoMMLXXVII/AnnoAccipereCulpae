package com.anno.accipere.culpae.config;

import javax.sql.DataSource;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Transaction ids now come from the sequence {@code transaction_seq} (so inserts
 * can be batched) instead of an identity column. On a database that already has
 * rows, a fresh sequence would start at 1 and collide with existing ids, so on
 * startup the sequence is moved past the highest id. Safe to run every time; it
 * only ever moves the sequence forward. PostgreSQL only.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TransactionSequenceAligner implements ApplicationRunner {

	private static final Logger logger = LogManager.getLogger(TransactionSequenceAligner.class);

	private final DataSource dataSource;

	public TransactionSequenceAligner(DataSource dataSource) {
		this.dataSource = dataSource;
	}

	@Override
	public void run(ApplicationArguments args) throws Exception {
		String product;
		try (var c = dataSource.getConnection()) {
			product = c.getMetaData().getDatabaseProductName();
		}
		if (!"PostgreSQL".equalsIgnoreCase(product)) {
			return;
		}
		JdbcTemplate jdbc = new JdbcTemplate(dataSource);
		Long max = jdbc.queryForObject("SELECT COALESCE(MAX(transaction_id), 0) FROM transaction", Long.class);
		Long current = jdbc.queryForObject("SELECT last_value FROM transaction_seq", Long.class);
		if (max != null && current != null && current <= max) {
			jdbc.queryForObject("SELECT setval('transaction_seq', ?)", Long.class, max + 1);
			logger.info("Moved transaction_seq past existing id {}", max);
		}
	}
}
