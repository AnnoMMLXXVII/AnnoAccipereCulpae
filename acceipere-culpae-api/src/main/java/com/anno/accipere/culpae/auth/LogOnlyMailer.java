package com.anno.accipere.culpae.auth;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * LOCAL DEVELOPMENT ONLY. Writes verification links to the server log instead
 * of emailing them. Enabled only with {@code MAIL_MODE=log}. Never use it on a
 * server other people can sign up on: anyone who can read the log could verify
 * any address.
 */
@Component
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "log")
public class LogOnlyMailer implements AccountMailer {

	private static final Logger logger = LogManager.getLogger(LogOnlyMailer.class);

	private final String verifyUrl;

	public LogOnlyMailer(@Value("${app.mail.verify-url}") String verifyUrl) {
		this.verifyUrl = verifyUrl;
		logger.warn("MAIL_MODE=log: verification links are written to this log. Local development only.");
	}

	@Override
	public void sendVerification(String email, String token) {
		logger.warn("[dev mail] Verify link for {}: {}#token={}", email, verifyUrl, token);
	}

	@Override
	public void sendAlreadyRegistered(String email) {
		logger.warn("[dev mail] Sign-up attempted for existing account {}", email);
	}

	@Override
	public void sendPasskeyAdded(String email, String label) {
		logger.warn("[dev mail] Passkey added to {}", email);
	}
}
