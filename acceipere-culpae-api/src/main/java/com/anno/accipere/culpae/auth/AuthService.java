package com.anno.accipere.culpae.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anno.accipere.culpae.model.AppUser;
import com.anno.accipere.culpae.model.EmailToken;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.respository.EmailTokenRepository;
import com.anno.accipere.culpae.response.ApiErrorHandler.FieldError;
import com.anno.accipere.culpae.response.RequestValidationException;

/**
 * Sign-up, email verification and password sign-in.
 * <p>
 * Sign-up gives the same answer whether or not the address already has an
 * account, so it cannot be used to find out who uses the app. Sign-in gives one
 * generic error for every failure and spends the same hashing time whether or
 * not the account exists.
 */
@Service
public class AuthService {

	/** Plain, conservative email shape check. The verification email is the real check. */
	private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]+$");
	private static final int MAX_EMAIL = 254;
	private static final Duration TOKEN_LIFETIME = Duration.ofHours(24);
	private static final String BAD_CREDENTIALS = "Email or password is incorrect";

	private final AppUserRepository users;
	private final EmailTokenRepository tokens;
	private final PasswordEncoder encoder;
	private final PasswordPolicy policy;
	private final AccountMailer mailer;
	private final LoginThrottle throttle;
	private final Clock clock;
	private final int loginLimitPerEmail;
	private final int loginLimitPerIp;
	private final int signupLimitPerIp;
	private final SecureRandom random = new SecureRandom();
	/** Hash of a random password, checked when the account does not exist so timing matches. */
	private final String dummyHash;

	public AuthService(AppUserRepository users, EmailTokenRepository tokens, PasswordEncoder encoder,
			PasswordPolicy policy, AccountMailer mailer, LoginThrottle throttle,
			@Value("${app.auth.login-limit-per-email:10}") int loginLimitPerEmail,
			@Value("${app.auth.login-limit-per-ip:50}") int loginLimitPerIp,
			@Value("${app.auth.signup-limit-per-ip:10}") int signupLimitPerIp) {
		this.users = users;
		this.tokens = tokens;
		this.encoder = encoder;
		this.policy = policy;
		this.mailer = mailer;
		this.throttle = throttle;
		this.clock = Clock.systemUTC();
		this.loginLimitPerEmail = loginLimitPerEmail;
		this.loginLimitPerIp = loginLimitPerIp;
		this.signupLimitPerIp = signupLimitPerIp;
		this.dummyHash = encoder.encode(UUID.randomUUID().toString() + UUID.randomUUID());
	}

	public static String normalizeEmail(String email) {
		return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
	}

	// ------------------------------------------------------------------ sign-up

	/**
	 * Starts a sign-up. Always ends the same way for the caller ("check your
	 * email"); what is mailed depends on whether the address is already registered.
	 */
	@Transactional
	public void signUp(String rawEmail, String password, String clientIp) {
		String email = normalizeEmail(rawEmail);
		List<FieldError> errors = new java.util.ArrayList<>();
		if (email.length() > MAX_EMAIL || !EMAIL.matcher(email).matches()) {
			errors.add(new FieldError(null, "email", "Enter a valid email address"));
		}
		policy.problems(password, email).forEach(p -> errors.add(new FieldError(null, "password", p)));
		if (!errors.isEmpty()) {
			throw new RequestValidationException(errors);
		}
		String ipKey = "signup-ip:" + clientIp;
		if (throttle.isBlocked(ipKey, signupLimitPerIp)) {
			throw new AuthException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later");
		}
		throttle.record(ipKey);

		// Hash first on every path so the response time doesn't reveal which path ran.
		String hash = encoder.encode(PasswordPolicy.normalize(password));
		Optional<AppUser> existing = users.findByEmail(email);
		if (existing.isPresent() && existing.get().getEmailVerifiedAt() != null) {
			mailer.sendAlreadyRegistered(email);
			return;
		}
		AppUser user = existing.orElseGet(() -> newUser(email));
		String token = newToken();
		EmailToken t = new EmailToken();
		t.setId(UUID.randomUUID());
		t.setUserId(user.getId());
		t.setTokenHash(sha256(token));
		t.setPurpose(EmailToken.Purpose.VERIFY_EMAIL);
		t.setPendingPasswordHash(hash);
		t.setCreatedAt(now());
		t.setExpiresAt(now().plus(TOKEN_LIFETIME));
		tokens.save(t);
		mailer.sendVerification(email, token);
	}

	private AppUser newUser(String email) {
		AppUser u = new AppUser();
		u.setId(UUID.randomUUID());
		u.setEmail(email);
		u.setCreatedAt(now());
		try {
			return users.saveAndFlush(u);
		} catch (DataIntegrityViolationException race) {
			// Two sign-ups for the same address at once: behave as if it already existed.
			throw new AuthException(HttpStatus.CONFLICT, "Please try again");
		}
	}

	// ------------------------------------------------------------- verification

	/**
	 * Uses a verification link: marks the address verified and sets the password
	 * chosen with that link. Every other open link for the account stops working.
	 */
	@Transactional
	public void verify(String token) {
		if (token == null || token.isBlank() || token.length() > 100) {
			throw invalidLink();
		}
		EmailToken t = tokens.findByTokenHash(sha256(token.trim())).orElseThrow(AuthService::invalidLink);
		if (t.getUsedAt() != null || t.getExpiresAt().isBefore(now()) || t.getPurpose() != EmailToken.Purpose.VERIFY_EMAIL) {
			throw invalidLink();
		}
		AppUser user = users.findById(t.getUserId()).orElseThrow(AuthService::invalidLink);
		if (user.getEmailVerifiedAt() == null) {
			user.setEmailVerifiedAt(now());
		}
		user.setPasswordHash(t.getPendingPasswordHash());
		users.save(user);
		tokens.retireAll(user.getId(), now());
		tokens.deleteExpiredBefore(now().minus(Duration.ofDays(7)));
	}

	private static AuthException invalidLink() {
		return new AuthException(HttpStatus.BAD_REQUEST, "This link is invalid or has expired");
	}

	// ------------------------------------------------------------------ sign-in

	/** Checks the password. Returns the user to put in the session, or throws 401/429. */
	@Transactional
	public AuthenticatedUser signIn(String rawEmail, String password, String clientIp) {
		String email = normalizeEmail(rawEmail);
		// Hashed so an oversized "email" can't bloat the throttle's memory.
		String emailKey = "login-email:" + sha256(email);
		String ipKey = "login-ip:" + clientIp;
		if (throttle.isBlocked(emailKey, loginLimitPerEmail) || throttle.isBlocked(ipKey, loginLimitPerIp)) {
			throw new AuthException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later");
		}
		String normalized = PasswordPolicy.normalize(password);
		if (normalized == null || normalized.isEmpty() || normalized.length() > PasswordPolicy.MAX_LENGTH * 2
				|| email.length() > MAX_EMAIL) {
			fail(emailKey, ipKey);
		}
		Optional<AppUser> found = users.findByEmail(email);
		boolean ok;
		if (found.isPresent() && found.get().canSignIn()) {
			ok = encoder.matches(normalized, found.get().getPasswordHash());
		} else {
			encoder.matches(normalized, dummyHash);
			ok = false;
		}
		if (!ok) {
			fail(emailKey, ipKey);
		}
		AppUser user = found.get();
		throttle.reset(emailKey);
		if (encoder.upgradeEncoding(user.getPasswordHash())) {
			user.setPasswordHash(encoder.encode(normalized));
			users.save(user);
		}
		return new AuthenticatedUser(user.getId(), user.getEmail());
	}

	private void fail(String emailKey, String ipKey) {
		throttle.record(emailKey);
		throttle.record(ipKey);
		throw new AuthException(HttpStatus.UNAUTHORIZED, BAD_CREDENTIALS);
	}

	// ------------------------------------------------------------------ helpers

	private Instant now() {
		return clock.instant();
	}

	private String newToken() {
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	static String sha256(String value) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
