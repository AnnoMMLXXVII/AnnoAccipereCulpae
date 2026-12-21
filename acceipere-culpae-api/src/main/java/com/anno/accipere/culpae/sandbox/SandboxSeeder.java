package com.anno.accipere.culpae.sandbox;

import java.io.InputStream;
import java.time.Instant;
import java.util.UUID;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import org.springframework.security.crypto.password.PasswordEncoder;

import com.anno.accipere.culpae.auth.PasswordPolicy;
import com.anno.accipere.culpae.facade.ExpenseFacade;
import com.anno.accipere.culpae.model.AppUser;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Sandbox only: creates a verified sandbox account and loads
 * static/sampleData.json into it, in the in-memory database, so the grid and
 * breakdown endpoints have data to show after signing in. Never active outside
 * the "sandbox" profile.
 */
@Component
@Profile("sandbox")
@ConditionalOnProperty(name = "app.sandbox.seed", havingValue = "true")
public class SandboxSeeder implements ApplicationRunner {

	private static final Logger logger = LogManager.getLogger(SandboxSeeder.class);

	private final ExpenseFacade facade;
	private final ObjectMapper mapper;
	private final AppUserRepository users;
	private final PasswordEncoder encoder;
	private final String email;
	private final String password;

	public SandboxSeeder(ExpenseFacade facade, ObjectMapper mapper, AppUserRepository users, PasswordEncoder encoder,
			@Value("${app.sandbox.email}") String email, @Value("${app.sandbox.password}") String password) {
		this.facade = facade;
		this.mapper = mapper;
		this.users = users;
		this.encoder = encoder;
		this.email = email;
		this.password = password;
	}

	@Override
	public void run(ApplicationArguments args) throws Exception {
		try (InputStream in = new ClassPathResource("static/sampleData.json").getInputStream()) {
			TransactionRequestObject[] rows = mapper.readValue(in, TransactionRequestObject[].class);
			AppUser user = new AppUser();
			user.setId(UUID.randomUUID());
			user.setEmail(email);
			user.setCreatedAt(Instant.now());
			user.setEmailVerifiedAt(Instant.now());
			user.setPasswordHash(encoder.encode(PasswordPolicy.normalize(password)));
			users.save(user);
			int saved = facade.insertTransaction(user.getId(), false, rows).inserted().map(java.util.List::size).orElse(0);
			logger.info("Sandbox seeded with {} sample transactions for {}", saved, email);
		}
	}
}
