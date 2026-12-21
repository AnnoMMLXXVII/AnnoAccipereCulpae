package com.anno.accipere.culpae.auth;

import java.io.Serializable;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anno.accipere.culpae.model.AppUser;
import com.anno.accipere.culpae.model.PasskeyCredential;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.respository.PasskeyRepository;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.credential.CredentialRecordImpl;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticatorTransport;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;

import jakarta.servlet.http.HttpSession;

/**
 * Passkeys (WebAuthn), built on webauthn4j.
 * <ul>
 * <li>Every ceremony uses a fresh 32-byte challenge kept in the server-side
 * session, single use, valid 5 minutes.</li>
 * <li>User verification (PIN, Face ID, fingerprint) is required, so a passkey
 * is a full sign-in on its own.</li>
 * <li>Only the configured origins and RP id are accepted, so a passkey can't be
 * used through a look-alike site.</li>
 * <li>The signature counter must not go backwards (cloned-key check).</li>
 * <li>Adding a passkey needs a sign-in within the last 15 minutes, so a
 * stolen session can't quietly add a lasting way in. The owner is emailed.</li>
 * </ul>
 */
@Service
public class PasskeyService {

	private static final Logger logger = LogManager.getLogger(PasskeyService.class);

	static final String REG_CHALLENGE = "webauthn.registration";
	static final String AUTH_CHALLENGE = "webauthn.authentication";
	private static final Duration CHALLENGE_LIFETIME = Duration.ofMinutes(5);
	private static final long TIMEOUT_MS = CHALLENGE_LIFETIME.toMillis();
	private static final int MAX_PASSKEYS = 20;
	private static final int MAX_LABEL = 60;
	private static final int MAX_CREDENTIAL_JSON = 64 * 1024;
	public static final String LOGIN_FAILED = "Passkey sign-in failed";
	/** ES256 and RS256: what every current platform authenticator supports. */
	private static final List<PublicKeyCredentialParameters> ALGORITHMS = List.of(
			new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256),
			new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.RS256));

	/** A challenge waiting in the session. */
	record PendingChallenge(byte[] challenge, long expiresAtMillis, UUID userId) implements Serializable {
	}

	public record PasskeyView(UUID id, String label, Instant createdAt, Instant lastUsedAt) {
		static PasskeyView of(PasskeyCredential c) {
			return new PasskeyView(c.getId(), c.getLabel(), c.getCreatedAt(), c.getLastUsedAt());
		}
	}

	private final PasskeyRepository passkeys;
	private final AppUserRepository users;
	private final AccountMailer mailer;
	private final LoginThrottle throttle;
	private final WebAuthnManager webAuthn = WebAuthnManager.createNonStrictWebAuthnManager();
	private final AttestedCredentialDataConverter credentialDataConverter = new AttestedCredentialDataConverter(
			new ObjectConverter());
	private final SecureRandom random = new SecureRandom();
	private final Clock clock = Clock.systemUTC();
	private final String rpId;
	private final String rpName;
	private final Set<Origin> origins;
	private final Duration recentSignIn;
	private final int loginLimitPerIp;

	public PasskeyService(PasskeyRepository passkeys, AppUserRepository users, AccountMailer mailer,
			LoginThrottle throttle, @Value("${app.webauthn.rp-id}") String rpId,
			@Value("${app.webauthn.rp-name:Accipere Culpae}") String rpName,
			@Value("${app.webauthn.origins}") String origins,
			@Value("${app.webauthn.recent-sign-in:PT15M}") Duration recentSignIn,
			@Value("${app.auth.login-limit-per-ip:50}") int loginLimitPerIp) {
		this.passkeys = passkeys;
		this.users = users;
		this.mailer = mailer;
		this.throttle = throttle;
		this.rpId = rpId;
		this.rpName = rpName;
		this.origins = Arrays.stream(origins.split(",")).map(String::trim).filter(o -> !o.isEmpty())
				.map(Origin::new).collect(Collectors.toUnmodifiableSet());
		if (this.origins.isEmpty() || origins.contains("*")) {
			throw new IllegalStateException("app.webauthn.origins must list exact origins");
		}
		this.recentSignIn = recentSignIn;
		this.loginLimitPerIp = loginLimitPerIp;
	}

	// ------------------------------------------------------------ registration

	/** Options for navigator.credentials.create(). Needs a recent sign-in. */
	@Transactional
	public Map<String, Object> registrationOptions(AuthenticatedUser who, HttpSession session) {
		Object at = session == null ? null : session.getAttribute(SessionStarter.SIGNED_IN_AT);
		if (!(at instanceof Long signedInAt) || clock.millis() - signedInAt > recentSignIn.toMillis()) {
			throw new AuthException(HttpStatus.FORBIDDEN, "Sign in again to add a passkey");
		}
		AppUser user = users.findById(who.id()).filter(AppUser::isActive)
				.orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED, "Sign in required"));
		if (passkeys.countByUserId(user.getId()) >= MAX_PASSKEYS) {
			throw new AuthException(HttpStatus.CONFLICT, "You already have the most passkeys allowed (" + MAX_PASSKEYS + ")");
		}
		if (user.getWebauthnUserHandle() == null) {
			user.setWebauthnUserHandle(b64(randomBytes(32)));
			users.save(user);
		}
		byte[] challenge = randomBytes(32);
		session.setAttribute(REG_CHALLENGE, new PendingChallenge(challenge, clock.millis() + TIMEOUT_MS, user.getId()));

		Map<String, Object> options = new LinkedHashMap<>();
		options.put("rp", Map.of("id", rpId, "name", rpName));
		options.put("user", Map.of("id", user.getWebauthnUserHandle(), "name", user.getEmail(), "displayName",
				user.getEmail()));
		options.put("challenge", b64(challenge));
		options.put("pubKeyCredParams", List.of(Map.of("type", "public-key", "alg", -7),
				Map.of("type", "public-key", "alg", -257)));
		options.put("timeout", TIMEOUT_MS);
		options.put("attestation", "none");
		options.put("authenticatorSelection",
				Map.of("residentKey", "required", "requireResidentKey", true, "userVerification", "required"));
		options.put("excludeCredentials", passkeys.findByUserIdOrderByCreatedAtAsc(user.getId()).stream()
				.map(PasskeyService::descriptor).toList());
		return options;
	}

	/** Checks the browser's answer to {@link #registrationOptions} and saves the passkey. */
	@Transactional
	public PasskeyView register(AuthenticatedUser who, HttpSession session, String credentialJson, String rawLabel) {
		PendingChallenge pending = session == null ? null : take(session, REG_CHALLENGE);
		if (pending == null || !who.id().equals(pending.userId())) {
			throw registrationFailed();
		}
		RegistrationData data;
		try {
			checkSize(credentialJson);
			ServerProperty server = serverProperty(pending.challenge());
			data = webAuthn.verifyRegistrationResponseJSON(credentialJson,
					new RegistrationParameters(server, ALGORITHMS, true, true));
		} catch (RuntimeException e) {
			logger.info("Passkey registration rejected: {}", e.getClass().getSimpleName());
			throw registrationFailed();
		}
		AuthenticatorData<?> authData = data.getAttestationObject().getAuthenticatorData();
		var attested = authData.getAttestedCredentialData();
		String credentialId = b64(attested.getCredentialId());
		if (passkeys.findByCredentialId(credentialId).isPresent()) {
			throw registrationFailed();
		}
		PasskeyCredential c = new PasskeyCredential();
		c.setId(UUID.randomUUID());
		c.setUserId(who.id());
		c.setCredentialId(credentialId);
		c.setAttestedCredentialData(credentialDataConverter.convert(attested));
		c.setSignCount(authData.getSignCount());
		c.setTransports(data.getTransports() == null ? null
				: data.getTransports().stream().map(AuthenticatorTransport::getValue).sorted()
						.collect(Collectors.joining(",")));
		c.setUvInitialized(authData.isFlagUV());
		c.setBackupEligible(authData.isFlagBE());
		c.setBackupState(authData.isFlagBS());
		c.setLabel(cleanLabel(rawLabel));
		c.setCreatedAt(clock.instant());
		passkeys.save(c);
		mailer.sendPasskeyAdded(who.email(), c.getLabel());
		return PasskeyView.of(c);
	}

	@Transactional(readOnly = true)
	public List<PasskeyView> list(UUID userId) {
		return passkeys.findByUserIdOrderByCreatedAtAsc(userId).stream().map(PasskeyView::of).toList();
	}

	/** Removes one of the user's own passkeys. False if it isn't theirs or doesn't exist. */
	@Transactional
	public boolean delete(UUID userId, UUID passkeyId) {
		Optional<PasskeyCredential> c = passkeys.findByIdAndUserId(passkeyId, userId);
		c.ifPresent(passkeys::delete);
		return c.isPresent();
	}

	// ----------------------------------------------------------------- sign-in

	/** Options for navigator.credentials.get(). Anyone may ask; rate-limited per IP. */
	public Map<String, Object> loginOptions(HttpSession session, String clientIp) {
		String ipKey = "passkey-options-ip:" + clientIp;
		if (throttle.isBlocked(ipKey, loginLimitPerIp * 2)) {
			throw new AuthException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later");
		}
		throttle.record(ipKey);
		byte[] challenge = randomBytes(32);
		session.setAttribute(AUTH_CHALLENGE, new PendingChallenge(challenge, clock.millis() + TIMEOUT_MS, null));
		Map<String, Object> options = new LinkedHashMap<>();
		options.put("challenge", b64(challenge));
		options.put("rpId", rpId);
		options.put("timeout", TIMEOUT_MS);
		options.put("userVerification", "required");
		// Empty: the browser offers the passkeys it holds for this site (discoverable credentials).
		options.put("allowCredentials", List.of());
		return options;
	}

	/** Checks a passkey sign-in. Returns the user for the new session, or throws 401 / 429. */
	@Transactional
	public AuthenticatedUser signIn(HttpSession session, String credentialJson, String clientIp) {
		String ipKey = "login-ip:" + clientIp;
		if (throttle.isBlocked(ipKey, loginLimitPerIp)) {
			throw new AuthException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later");
		}
		PendingChallenge pending = session == null ? null : take(session, AUTH_CHALLENGE);
		if (pending == null) {
			throw loginFailed(ipKey);
		}
		try {
			checkSize(credentialJson);
			AuthenticationData parsed = webAuthn.parseAuthenticationResponseJSON(credentialJson);
			PasskeyCredential stored = passkeys.findByCredentialId(b64(parsed.getCredentialId()))
					.orElseThrow(() -> loginFailed(ipKey));
			AppUser user = users.findById(stored.getUserId()).filter(AppUser::isActive)
					.orElseThrow(() -> loginFailed(ipKey));
			// The authenticator says whose passkey this is; it must match our record.
			byte[] handle = parsed.getUserHandle();
			if (handle == null || user.getWebauthnUserHandle() == null
					|| !Arrays.equals(handle, Base64.getUrlDecoder().decode(user.getWebauthnUserHandle()))) {
				throw loginFailed(ipKey);
			}
			CredentialRecordImpl record = new CredentialRecordImpl(null, stored.isUvInitialized(),
					stored.isBackupEligible(), stored.isBackupState(), stored.getSignCount(),
					credentialDataConverter.convert(stored.getAttestedCredentialData()), null, null, null, null);
			AuthenticationData verified = webAuthn.verify(parsed,
					new AuthenticationParameters(serverProperty(pending.challenge()), record, null, true, true));
			var authData = verified.getAuthenticatorData();
			stored.setSignCount(authData.getSignCount());
			stored.setBackupState(authData.isFlagBS());
			stored.setUvInitialized(stored.isUvInitialized() || authData.isFlagUV());
			stored.setLastUsedAt(clock.instant());
			passkeys.save(stored);
			return new AuthenticatedUser(user.getId(), user.getEmail());
		} catch (AuthException e) {
			throw e;
		} catch (RuntimeException e) {
			logger.info("Passkey sign-in rejected: {}", e.getClass().getSimpleName());
			throw loginFailed(ipKey);
		}
	}

	// ----------------------------------------------------------------- helpers

	/** Removes the pending challenge (single use) and returns it if it hasn't expired. */
	private PendingChallenge take(HttpSession session, String attribute) {
		Object value = session.getAttribute(attribute);
		session.removeAttribute(attribute);
		if (value instanceof PendingChallenge p && clock.millis() <= p.expiresAtMillis()) {
			return p;
		}
		return null;
	}

	private ServerProperty serverProperty(byte[] challenge) {
		return ServerProperty.builder().origins(origins).rpId(rpId).challenge(new DefaultChallenge(challenge)).build();
	}

	private static Map<String, Object> descriptor(PasskeyCredential c) {
		Map<String, Object> d = new LinkedHashMap<>();
		d.put("type", "public-key");
		d.put("id", c.getCredentialId());
		if (c.getTransports() != null && !c.getTransports().isBlank()) {
			d.put("transports", List.of(c.getTransports().split(",")));
		}
		return d;
	}

	static String cleanLabel(String raw) {
		String label = raw == null ? "" : raw.replaceAll("\\p{Cntrl}", "").strip();
		if (label.isEmpty()) {
			label = "Passkey";
		}
		if (label.codePointCount(0, label.length()) > MAX_LABEL) {
			label = label.substring(0, label.offsetByCodePoints(0, MAX_LABEL));
		}
		return label;
	}

	private static void checkSize(String json) {
		if (json == null || json.length() > MAX_CREDENTIAL_JSON) {
			throw new IllegalArgumentException("credential missing or too large");
		}
	}

	private AuthException loginFailed(String ipKey) {
		throttle.record(ipKey);
		return new AuthException(HttpStatus.UNAUTHORIZED, LOGIN_FAILED);
	}

	private static AuthException registrationFailed() {
		return new AuthException(HttpStatus.BAD_REQUEST, "The passkey could not be verified. Please try again");
	}

	private byte[] randomBytes(int n) {
		byte[] b = new byte[n];
		random.nextBytes(b);
		return b;
	}

	private static String b64(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
