package com.anno.accipere.culpae.sandbox;

import java.io.InputStream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.anno.accipere.culpae.facade.ExpenseFacade;
import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Sandbox only: loads static/sampleData.json into the in-memory database at
 * startup so the grid and breakdown endpoints have data to show. Never active
 * outside the "sandbox" profile.
 */
@Component
@Profile("sandbox")
@ConditionalOnProperty(name = "app.sandbox.seed", havingValue = "true")
public class SandboxSeeder implements ApplicationRunner {

	private static final Logger logger = LogManager.getLogger(SandboxSeeder.class);

	private final ExpenseFacade facade;
	private final ObjectMapper mapper;

	public SandboxSeeder(ExpenseFacade facade, ObjectMapper mapper) {
		this.facade = facade;
		this.mapper = mapper;
	}

	@Override
	public void run(ApplicationArguments args) throws Exception {
		try (InputStream in = new ClassPathResource("static/sampleData.json").getInputStream()) {
			TransactionRequestObject[] rows = mapper.readValue(in, TransactionRequestObject[].class);
			int saved = facade.insertTransaction(false, rows).inserted().map(java.util.List::size).orElse(0);
			logger.info("Sandbox seeded with {} sample transactions", saved);
		}
	}
}
