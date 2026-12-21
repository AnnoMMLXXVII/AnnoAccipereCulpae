package com.anno.accipere.culpae.auth;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Password rules from NIST SP 800-63B-4 for a password that is the only factor:
 * at least 15 characters, up to 128, any characters including spaces and
 * emoji, and no composition rules (no "must contain a symbol"). Instead, known
 * common passwords and passwords built from the email address are rejected.
 * <p>
 * Passwords are Unicode-normalised (NFKC) before checking and hashing, so the
 * same password typed on different keyboards still matches.
 */
@Component
public class PasswordPolicy {

	public static final int MIN_LENGTH = 15;
	public static final int MAX_LENGTH = 128;

	private final Set<String> blocked;

	public PasswordPolicy() {
		this.blocked = load("security/common-passwords.txt");
	}

	public static String normalize(String password) {
		return password == null ? null : Normalizer.normalize(password, Normalizer.Form.NFKC);
	}

	/** Problems with the password, empty if it is acceptable. Never echoes the password. */
	public List<String> problems(String password, String email) {
		List<String> problems = new ArrayList<>();
		String p = normalize(password);
		if (p == null || p.isEmpty()) {
			problems.add("Password is required");
			return problems;
		}
		int length = p.codePointCount(0, p.length());
		if (length < MIN_LENGTH) {
			problems.add("Password must be at least " + MIN_LENGTH + " characters");
		}
		if (length > MAX_LENGTH) {
			problems.add("Password must be at most " + MAX_LENGTH + " characters");
		}
		String lower = p.toLowerCase(Locale.ROOT);
		if (blocked.contains(lower)) {
			problems.add("Password is too common. Try a longer phrase of unrelated words");
		}
		if (p.codePoints().distinct().count() < 4) {
			problems.add("Password repeats too few characters");
		}
		if (email != null) {
			String local = email.toLowerCase(Locale.ROOT).split("@", 2)[0];
			if (local.length() >= 4 && lower.contains(local)) {
				problems.add("Password must not contain your email address");
			}
		}
		return problems;
	}

	private static Set<String> load(String resource) {
		Set<String> set = new HashSet<>();
		try (BufferedReader r = new BufferedReader(
				new InputStreamReader(new ClassPathResource(resource).getInputStream(), StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				if (!line.isBlank() && !line.startsWith("#")) {
					set.add(line.trim());
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Missing password blocklist " + resource, e);
		}
		return Set.copyOf(set);
	}
}
