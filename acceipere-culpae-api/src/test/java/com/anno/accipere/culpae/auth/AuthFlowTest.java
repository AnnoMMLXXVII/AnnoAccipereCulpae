package com.anno.accipere.culpae.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.anno.accipere.culpae.model.AppUser;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.respository.EmailTokenRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Sign-up, verification, sign-in and sign-out, through the real HTTP layer. */
@SpringBootTest
@ActiveProfiles("h2")
class AuthFlowTest {

	static final String GOOD = "correct horse battery staple";
	static final String OTHER = "a different long passphrase here";

	@Autowired WebApplicationContext context;
	@Autowired ObjectMapper json;
	@Autowired AppUserRepository users;
	@Autowired EmailTokenRepository tokens;
	@Autowired CapturingMailer mailer;
	@Autowired LoginThrottle throttle;

	MockMvc mvc;

	@BeforeEach
	void setUp() {
		tokens.deleteAll();
		users.deleteAll();
		mailer.verificationTokens.clear();
		mailer.alreadyRegistered.clear();
		throttle.clearAll();
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
	}

	ResultActions postJson(String path, Object body) throws Exception {
		return mvc.perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
	}

	ResultActions signUp(String email, String password) throws Exception {
		return postJson("/auth/signup", Map.of("email", email, "password", password));
	}

	ResultActions signIn(String email, String password) throws Exception {
		return postJson("/auth/login", Map.of("email", email, "password", password));
	}

	void verify(String email) throws Exception {
		postJson("/auth/verify", Map.of("token", mailer.verificationTokens.get(email))).andExpect(status().isNoContent());
	}

	MockHttpSession signedIn(String email, String password) throws Exception {
		MvcResult r = signIn(email, password).andExpect(status().isOk()).andReturn();
		return (MockHttpSession) r.getRequest().getSession(false);
	}

	@Test
	void signUpVerifySignInUseApiSignOut() throws Exception {
		signUp("New.User@Example.test ", GOOD).andExpect(status().isAccepted());
		AppUser u = users.findByEmail("new.user@example.test").orElseThrow();
		assertThat(u.getEmailVerifiedAt()).isNull();
		assertThat(u.getPasswordHash()).isNull();

		// Not usable before the address is verified.
		signIn("new.user@example.test", GOOD).andExpect(status().isUnauthorized());

		verify("new.user@example.test");
		AppUser verified = users.findByEmail("new.user@example.test").orElseThrow();
		assertThat(verified.getPasswordHash()).startsWith("$argon2id$").doesNotContain(GOOD);

		MockHttpSession session = signedIn("NEW.USER@example.test", GOOD);
		mvc.perform(get("/auth/me").session(session)).andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value("new.user@example.test"));
		mvc.perform(get("/expense/").session(session)).andExpect(status().isNoContent());

		mvc.perform(post("/auth/logout").with(csrf()).session(session)).andExpect(status().isNoContent());
		mvc.perform(get("/expense/").session(session)).andExpect(status().isUnauthorized());
	}

	@Test
	void signUpAnswersTheSameForRegisteredAddresses() throws Exception {
		signUp("taken@example.test", GOOD);
		verify("taken@example.test");
		String first = signUp("fresh@example.test", GOOD).andExpect(status().isAccepted()).andReturn().getResponse()
				.getContentAsString();
		String again = signUp("taken@example.test", OTHER).andExpect(status().isAccepted()).andReturn().getResponse()
				.getContentAsString();
		assertThat(again).isEqualTo(first);
		// The real owner is told instead; their password is unchanged.
		assertThat(mailer.alreadyRegistered).containsKey("taken@example.test");
		signIn("taken@example.test", GOOD).andExpect(status().isOk());
		signIn("taken@example.test", OTHER).andExpect(status().isUnauthorized());
	}

	@Test
	void someoneElseSigningUpWithYourAddressCannotSetYourPassword() throws Exception {
		signUp("victim@example.test", GOOD);
		String victimsLink = mailer.verificationTokens.get("victim@example.test");
		// Attacker signs up with the same, still unverified, address and their own password.
		signUp("victim@example.test", OTHER).andExpect(status().isAccepted());
		// The victim clicks the link from their first email.
		postJson("/auth/verify", Map.of("token", victimsLink)).andExpect(status().isNoContent());
		signIn("victim@example.test", OTHER).andExpect(status().isUnauthorized());
		signIn("victim@example.test", GOOD).andExpect(status().isOk());
	}

	@Test
	void linksAreSingleUseAndBadLinksFail() throws Exception {
		signUp("once@example.test", GOOD);
		String token = mailer.verificationTokens.get("once@example.test");
		postJson("/auth/verify", Map.of("token", token)).andExpect(status().isNoContent());
		postJson("/auth/verify", Map.of("token", token)).andExpect(status().isBadRequest());
		postJson("/auth/verify", Map.of("token", "made-up")).andExpect(status().isBadRequest());
		// Only a hash of the token is stored.
		assertThat(tokens.findAll()).noneMatch(t -> t.getTokenHash().equals(token));
	}

	@Test
	void weakPasswordsAndBadEmailsAreRejected() throws Exception {
		signUp("short@example.test", "tooShort1!").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].field").value("password"));
		signUp("common@example.test", "123456789012345").andExpect(status().isBadRequest());
		signUp("johnsmith@example.test", "johnsmith-is-my-password").andExpect(status().isBadRequest());
		signUp("not-an-email", GOOD).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[0].field").value("email"));
		assertThat(users.count()).isZero();
		// Errors never echo the password back.
		String body = signUp("short@example.test", "tooShort1!").andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain("tooShort1!");
	}

	@Test
	void wrongPasswordAndUnknownEmailGiveTheSameAnswer() throws Exception {
		signUp("known@example.test", GOOD);
		verify("known@example.test");
		String wrong = signIn("known@example.test", OTHER).andExpect(status().isUnauthorized()).andReturn().getResponse()
				.getContentAsString();
		String unknown = signIn("nobody@example.test", OTHER).andExpect(status().isUnauthorized()).andReturn()
				.getResponse().getContentAsString();
		assertThat(unknown).isEqualTo(wrong);
	}

	@Test
	void repeatedFailuresAreThrottled() throws Exception {
		signUp("target@example.test", GOOD);
		verify("target@example.test");
		for (int i = 0; i < 10; i++) {
			signIn("target@example.test", OTHER).andExpect(status().isUnauthorized());
		}
		// Even the right password is refused until the window passes.
		signIn("target@example.test", GOOD).andExpect(status().isTooManyRequests());
		// Other accounts are not affected.
		signUp("bystander@example.test", GOOD);
		verify("bystander@example.test");
		signIn("bystander@example.test", GOOD).andExpect(status().isOk());
	}

	@Test
	void signInGivesANewSessionAndSignOutEverywhereEndsAllSessions() throws Exception {
		signUp("multi@example.test", GOOD);
		verify("multi@example.test");
		MockHttpSession before = new MockHttpSession();
		MvcResult r = mvc.perform(post("/auth/login").session(before).with(csrf()).contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(Map.of("email", "multi@example.test", "password", GOOD))))
				.andExpect(status().isOk()).andReturn();
		MockHttpSession laptop = (MockHttpSession) r.getRequest().getSession(false);
		assertThat(laptop.getId()).isNotEqualTo(before.getId());
		assertThat(before.isInvalid()).isTrue();

		MockHttpSession phone = signedIn("multi@example.test", GOOD);
		mvc.perform(get("/auth/me").session(phone)).andExpect(status().isOk());
		mvc.perform(post("/auth/logout-all").with(csrf()).session(laptop)).andExpect(status().isNoContent());
		mvc.perform(get("/auth/me").session(phone)).andExpect(status().isUnauthorized());
		mvc.perform(get("/auth/me").session(laptop)).andExpect(status().isUnauthorized());
	}

	@Test
	void sessionEndsAfterTheAbsoluteLimit() throws Exception {
		signUp("long@example.test", GOOD);
		verify("long@example.test");
		MockHttpSession session = signedIn("long@example.test", GOOD);
		session.setAttribute(AuthController.SIGNED_IN_AT, System.currentTimeMillis() - 25L * 60 * 60 * 1000);
		mvc.perform(get("/auth/me").session(session)).andExpect(status().isUnauthorized());
	}
}
