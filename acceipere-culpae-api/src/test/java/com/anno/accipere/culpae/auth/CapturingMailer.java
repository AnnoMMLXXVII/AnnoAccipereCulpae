package com.anno.accipere.culpae.auth;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** TEST ONLY: keeps the last verification token per address instead of sending mail. */
@Component
@Primary
public class CapturingMailer implements AccountMailer {

	public final Map<String, String> verificationTokens = new ConcurrentHashMap<>();
	public final Map<String, Integer> alreadyRegistered = new ConcurrentHashMap<>();
	public final Map<String, String> passkeyAdded = new ConcurrentHashMap<>();

	@Override
	public void sendVerification(String email, String token) {
		verificationTokens.put(email, token);
	}

	@Override
	public void sendAlreadyRegistered(String email) {
		alreadyRegistered.merge(email, 1, Integer::sum);
	}

	@Override
	public void sendPasskeyAdded(String email, String label) {
		passkeyAdded.put(email, label);
	}
}
