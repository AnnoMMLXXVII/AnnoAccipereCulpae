package com.anno.accipere.culpae.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import jakarta.servlet.http.Cookie;

/**
 * The real CSRF round trip, the way Angular does it. Own application context
 * (the property below) because spring-security-test's csrf() helper, used by
 * the other tests, swaps the token store in the shared context.
 */
@SpringBootTest(properties = "test.context=csrf-real-cookie")
@ActiveProfiles("h2")
class CsrfCookieTest {

	@Autowired WebApplicationContext context;

	@Test
	void cookieThenHeaderIsAcceptedAndMissingTokenIsRefused() throws Exception {
		MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		String body = "{\"email\":\"nobody@example.test\",\"password\":\"correct horse battery staple\"}";

		mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isForbidden());

		MockHttpServletResponse res = mvc.perform(get("/auth/csrf")).andExpect(status().isNoContent()).andReturn()
				.getResponse();
		Cookie cookie = res.getCookie("XSRF-TOKEN");
		assertThat(cookie).isNotNull();
		assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
		assertThat(cookie.isHttpOnly()).isFalse(); // Angular must be able to read it
		String token = cookie.getValue();

		// With the cookie echoed in the header, the request gets past CSRF (401 = wrong password, not 403).
		mvc.perform(post("/auth/login").cookie(new Cookie("XSRF-TOKEN", token)).header("X-XSRF-TOKEN", token)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
		// A header that doesn't match the cookie is refused.
		mvc.perform(post("/auth/login").cookie(new Cookie("XSRF-TOKEN", token)).header("X-XSRF-TOKEN", "forged")
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
	}
}
