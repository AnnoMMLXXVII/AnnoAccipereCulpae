package com.anno.accipere.culpae.testsupport;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.anno.accipere.culpae.auth.AuthenticatedUser;
import com.anno.accipere.culpae.model.AppUser;
import com.anno.accipere.culpae.respository.AppUserRepository;

/** TEST ONLY: makes users and MockMvc clients signed in as them. */
public final class TestUsers {

	private TestUsers() {
	}

	/** A verified user (no password: tests sign in through the security context). */
	public static AuthenticatedUser create(AppUserRepository users, String email) {
		AppUser u = new AppUser();
		u.setId(UUID.randomUUID());
		u.setEmail(email);
		u.setCreatedAt(Instant.now());
		u.setEmailVerifiedAt(Instant.now());
		users.save(u);
		return new AuthenticatedUser(u.getId(), u.getEmail());
	}

	public static RequestPostProcessor as(AuthenticatedUser user) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(user, null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
	}

	/** Every request from this client is signed in as the user and carries a CSRF token. */
	public static MockMvc mvcAs(WebApplicationContext context, AuthenticatedUser user) {
		return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity())
				.defaultRequest(get("/").with(as(user)).with(csrf())).build();
	}
}
