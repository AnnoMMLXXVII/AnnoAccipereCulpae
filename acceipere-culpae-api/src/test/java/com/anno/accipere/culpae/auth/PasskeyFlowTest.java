package com.anno.accipere.culpae.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.anno.accipere.culpae.model.AppUser;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.respository.EmailTokenRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webauthn4j.data.AttestationConveyancePreference;
import com.webauthn4j.data.AuthenticatorAssertionResponse;
import com.webauthn4j.data.AuthenticatorAttestationResponse;
import com.webauthn4j.data.AuthenticatorSelectionCriteria;
import com.webauthn4j.data.PublicKeyCredential;
import com.webauthn4j.data.PublicKeyCredentialCreationOptions;
import com.webauthn4j.data.PublicKeyCredentialDescriptor;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialRequestOptions;
import com.webauthn4j.data.PublicKeyCredentialRpEntity;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.PublicKeyCredentialUserEntity;
import com.webauthn4j.data.ResidentKeyRequirement;
import com.webauthn4j.data.UserVerificationRequirement;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.test.authenticator.webauthn.NoneAttestationAuthenticator;
import com.webauthn4j.test.EmulatorUtil;
import com.webauthn4j.test.client.ClientPlatform;

/**
 * Passkey registration and sign-in through the HTTP API, with a software
 * authenticator (webauthn4j-test) playing the browser and the device.
 */
@SpringBootTest
@ActiveProfiles("h2")
class PasskeyFlowTest {

	static final String PASSWORD = "correct horse battery staple";
	static final Origin UI = new Origin("http://localhost:4200");

	@Autowired WebApplicationContext context;
	@Autowired ObjectMapper json;
	@Autowired AppUserRepository users;
	@Autowired EmailTokenRepository tokens;
	@Autowired CapturingMailer mailer;
	@Autowired LoginThrottle throttle;
	@Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

	MockMvc mvc;

	@BeforeEach
	void setUp() {
		jdbc.update("delete from passkey_credential");
		tokens.deleteAll();
		users.deleteAll();
		throttle.clearAll();
		mailer.verificationTokens.clear();
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
	}

	// ------------------------------------------------------------ helpers

	static byte[] dec(String s) {
		return Base64.getUrlDecoder().decode(s);
	}

	static String enc(byte[] b) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
	}

	ResultActions postJson(String path, MockHttpSession session, Object body) throws Exception {
		var req = post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
		return mvc.perform(session == null ? req : req.session(session));
	}

	MockHttpSession signedInWithPassword(String email) throws Exception {
		postJson("/auth/signup", null, Map.of("email", email, "password", PASSWORD)).andExpect(status().isAccepted());
		postJson("/auth/verify", null, Map.of("token", mailer.verificationTokens.get(email))).andExpect(status().isNoContent());
		return (MockHttpSession) postJson("/auth/login", null, Map.of("email", email, "password", PASSWORD))
				.andExpect(status().isOk()).andReturn().getRequest().getSession(false);
	}

	JsonNode registrationOptions(MockHttpSession session) throws Exception {
		String body = mvc.perform(post("/auth/passkeys/register/options").with(csrf()).session(session))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return json.readTree(body);
	}

	/** What the browser would send back from navigator.credentials.create(). */
	Map<String, Object> create(ClientPlatform device, JsonNode o) {
		List<PublicKeyCredentialDescriptor> exclude = new ArrayList<>();
		o.get("excludeCredentials").forEach(e -> exclude.add(
				new PublicKeyCredentialDescriptor(PublicKeyCredentialType.PUBLIC_KEY, dec(e.get("id").asText()), null)));
		PublicKeyCredentialCreationOptions options = new PublicKeyCredentialCreationOptions(
				new PublicKeyCredentialRpEntity(o.at("/rp/id").asText(), o.at("/rp/name").asText()),
				new PublicKeyCredentialUserEntity(dec(o.at("/user/id").asText()), o.at("/user/name").asText(),
						o.at("/user/displayName").asText()),
				new DefaultChallenge(dec(o.get("challenge").asText())),
				List.of(new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256)),
				o.get("timeout").asLong(), exclude,
				new AuthenticatorSelectionCriteria(null, true, ResidentKeyRequirement.REQUIRED,
						UserVerificationRequirement.REQUIRED),
				AttestationConveyancePreference.NONE, null);
		PublicKeyCredential<AuthenticatorAttestationResponse, ?> c = device.create(options);
		Map<String, Object> response = new LinkedHashMap<>();
		response.put("clientDataJSON", enc(c.getResponse().getClientDataJSON()));
		response.put("attestationObject", enc(c.getResponse().getAttestationObject()));
		response.put("transports", List.of("internal"));
		return credential(c.getRawId(), response);
	}

	/** What the browser would send back from navigator.credentials.get(). */
	Map<String, Object> assertion(ClientPlatform device, JsonNode o, byte[] credentialId) {
		PublicKeyCredentialRequestOptions options = new PublicKeyCredentialRequestOptions(
				new DefaultChallenge(dec(o.get("challenge").asText())), o.get("timeout").asLong(),
				o.get("rpId").asText(),
				List.of(new PublicKeyCredentialDescriptor(PublicKeyCredentialType.PUBLIC_KEY, credentialId, null)),
				UserVerificationRequirement.REQUIRED, null);
		PublicKeyCredential<AuthenticatorAssertionResponse, ?> c = device.get(options);
		Map<String, Object> response = new LinkedHashMap<>();
		response.put("clientDataJSON", enc(c.getResponse().getClientDataJSON()));
		response.put("authenticatorData", enc(c.getResponse().getAuthenticatorData()));
		response.put("signature", enc(c.getResponse().getSignature()));
		if (c.getResponse().getUserHandle() != null) {
			response.put("userHandle", enc(c.getResponse().getUserHandle()));
		}
		return credential(c.getRawId(), response);
	}

	static Map<String, Object> credential(byte[] rawId, Map<String, Object> response) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", enc(rawId));
		m.put("rawId", enc(rawId));
		m.put("type", "public-key");
		m.put("response", response);
		m.put("clientExtensionResults", Map.of());
		return m;
	}

	static ClientPlatform device(Origin origin) {
		ClientPlatform p = EmulatorUtil.createClientPlatform(new NoneAttestationAuthenticator());
		p.setOrigin(origin);
		return p;
	}

	MockHttpSession loginOptionsSession(JsonNode[] out) throws Exception {
		var r = mvc.perform(post("/auth/passkeys/login/options").with(csrf())).andExpect(status().isOk()).andReturn();
		out[0] = json.readTree(r.getResponse().getContentAsString());
		return (MockHttpSession) r.getRequest().getSession(false);
	}

	/** Signs up, adds one passkey, returns its credential id. */
	byte[] registerPasskey(String email, ClientPlatform device) throws Exception {
		MockHttpSession s = signedInWithPassword(email);
		Map<String, Object> cred = create(device, registrationOptions(s));
		postJson("/auth/passkeys/register", s, Map.of("credential", cred, "label", "My laptop"))
				.andExpect(status().isCreated());
		return dec((String) cred.get("rawId"));
	}

	// ------------------------------------------------------------ tests

	@Test
	void registerThenSignInWithPasskeyOnly() throws Exception {
		ClientPlatform device = device(UI);
		MockHttpSession s = signedInWithPassword("pk@example.test");
		JsonNode options = registrationOptions(s);
		assertThat(options.at("/authenticatorSelection/residentKey").asText()).isEqualTo("required");
		assertThat(options.at("/authenticatorSelection/userVerification").asText()).isEqualTo("required");
		// The user handle is random, not the email or the database id.
		AppUser user = users.findByEmail("pk@example.test").orElseThrow();
		assertThat(options.at("/user/id").asText()).isNotEqualTo(user.getId().toString()).doesNotContain("pk");
		assertThat(dec(options.at("/user/id").asText())).hasSize(32);

		Map<String, Object> cred = create(device, options);
		postJson("/auth/passkeys/register", s, Map.of("credential", cred, "label", " Work\u0007 laptop "))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.label").value("Work laptop"))
				.andExpect(jsonPath("$.id").isNotEmpty());
		assertThat(mailer.passkeyAdded).containsKey("pk@example.test");
		mvc.perform(get("/auth/passkeys").session(s)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
		// Asking again lists it so the same device isn't registered twice.
		assertThat(registrationOptions(s).get("excludeCredentials").get(0).get("id").asText()).isEqualTo(cred.get("id"));

		// New visitor, no password: sign in with the passkey.
		JsonNode[] o = new JsonNode[1];
		MockHttpSession anon = loginOptionsSession(o);
		assertThat(o[0].get("allowCredentials")).isEmpty();
		assertThat(o[0].get("userVerification").asText()).isEqualTo("required");
		var res = postJson("/auth/passkeys/login", anon, Map.of("credential", assertion(device, o[0], dec((String) cred.get("rawId")))))
				.andExpect(status().isOk()).andExpect(jsonPath("$.email").value("pk@example.test")).andReturn();
		MockHttpSession signedIn = (MockHttpSession) res.getRequest().getSession(false);
		assertThat(signedIn.getId()).isNotEqualTo(anon.getId());
		mvc.perform(get("/auth/me").session(signedIn)).andExpect(status().isOk());
		mvc.perform(get("/auth/passkeys").session(signedIn)).andExpect(jsonPath("$[0].lastUsedAt").isNotEmpty());
	}

	@Test
	void challengesAreSingleUse() throws Exception {
		ClientPlatform device = device(UI);
		byte[] id = registerPasskey("replay@example.test", device);
		JsonNode[] o = new JsonNode[1];
		MockHttpSession anon = loginOptionsSession(o);
		Map<String, Object> assertion = assertion(device, o[0], id);
		postJson("/auth/passkeys/login", anon, Map.of("credential", assertion)).andExpect(status().isOk());
		// Replaying the same signed answer fails, in a session that holds a fresh challenge too.
		MockHttpSession again = loginOptionsSession(o);
		postJson("/auth/passkeys/login", again, Map.of("credential", assertion)).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value(PasskeyService.LOGIN_FAILED));
		// A challenge is used up by any attempt, even a failed one.
		MockHttpSession once = loginOptionsSession(o);
		Map<String, Object> valid = assertion(device, o[0], id);
		postJson("/auth/passkeys/login", once, Map.of("credential", Map.of("id", "AAAA"))).andExpect(status().isUnauthorized());
		postJson("/auth/passkeys/login", once, Map.of("credential", valid)).andExpect(status().isUnauthorized());
		// And without any challenge at all.
		postJson("/auth/passkeys/login", null, Map.of("credential", assertion)).andExpect(status().isUnauthorized());
	}

	@Test
	void wrongSiteIsRejected() throws Exception {
		ClientPlatform device = device(UI);
		byte[] id = registerPasskey("phish@example.test", device);
		// Same passkey, but the browser is on a look-alike site.
		device.setOrigin(new Origin("https://accipere-culpae.evil.example"));
		JsonNode[] o = new JsonNode[1];
		MockHttpSession anon = loginOptionsSession(o);
		postJson("/auth/passkeys/login", anon, Map.of("credential", assertion(device, o[0], id)))
				.andExpect(status().isUnauthorized());

		MockHttpSession s = signedInWithPassword("phish2@example.test");
		Map<String, Object> cred = create(device(new Origin("https://evil.example")), registrationOptions(s));
		postJson("/auth/passkeys/register", s, Map.of("credential", cred)).andExpect(status().isBadRequest());
	}

	@Test
	void addingAPasskeyNeedsARecentSignIn() throws Exception {
		MockHttpSession s = signedInWithPassword("stale@example.test");
		s.setAttribute(SessionStarter.SIGNED_IN_AT, System.currentTimeMillis() - 16 * 60 * 1000L);
		mvc.perform(post("/auth/passkeys/register/options").with(csrf()).session(s)).andExpect(status().isForbidden());
		mvc.perform(post("/auth/passkeys/register/options").with(csrf())).andExpect(status().isUnauthorized());
	}

	@Test
	void registrationAnswerMustMatchItsOwnChallenge() throws Exception {
		MockHttpSession s = signedInWithPassword("mixup@example.test");
		Map<String, Object> cred = create(device(UI), registrationOptions(s));
		registrationOptions(s); // a newer challenge replaces the old one
		postJson("/auth/passkeys/register", s, Map.of("credential", cred)).andExpect(status().isBadRequest());
	}

	@Test
	void passkeysCanOnlyBeSeenAndDeletedByTheirOwner() throws Exception {
		registerPasskey("owner@example.test", device(UI));
		MockHttpSession other = signedInWithPassword("other@example.test");
		String ownersId = jdbc.queryForObject("select cast(id as varchar) from passkey_credential", String.class);
		mvc.perform(get("/auth/passkeys").session(other)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(delete("/auth/passkeys/" + ownersId).with(csrf()).session(other)).andExpect(status().isNotFound());
		assertThat(jdbc.queryForObject("select count(*) from passkey_credential", Integer.class)).isEqualTo(1);

		MockHttpSession owner = (MockHttpSession) postJson("/auth/login", null,
				Map.of("email", "owner@example.test", "password", PASSWORD)).andReturn().getRequest().getSession(false);
		mvc.perform(delete("/auth/passkeys/" + ownersId).with(csrf()).session(owner)).andExpect(status().isNoContent());
		assertThat(jdbc.queryForObject("select count(*) from passkey_credential", Integer.class)).isZero();
		mvc.perform(get("/auth/passkeys")).andExpect(status().isUnauthorized());
	}

	@Test
	void disabledAccountCannotSignInWithPasskey() throws Exception {
		ClientPlatform device = device(UI);
		byte[] id = registerPasskey("gone@example.test", device);
		AppUser u = users.findByEmail("gone@example.test").orElseThrow();
		u.setDisabledAt(Instant.now());
		users.save(u);
		JsonNode[] o = new JsonNode[1];
		MockHttpSession anon = loginOptionsSession(o);
		postJson("/auth/passkeys/login", anon, Map.of("credential", assertion(device, o[0], id))).andExpect(status().isUnauthorized());
	}

	@Test
	void garbageCredentialIsAPlainFailure() throws Exception {
		JsonNode[] o = new JsonNode[1];
		MockHttpSession anon = loginOptionsSession(o);
		postJson("/auth/passkeys/login", anon, Map.of("credential", Map.of("id", "AAAA", "type", "public-key")))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value(PasskeyService.LOGIN_FAILED));
	}

	@Test
	void labelsAreCleanedAndCapped() {
		assertThat(PasskeyService.cleanLabel(null)).isEqualTo("Passkey");
		assertThat(PasskeyService.cleanLabel("  \n ")).isEqualTo("Passkey");
		assertThat(PasskeyService.cleanLabel("x".repeat(100))).hasSize(60);
	}
}
