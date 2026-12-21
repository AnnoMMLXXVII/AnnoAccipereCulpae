package com.anno.accipere.culpae.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * The only place the API learns who is calling. The id comes from the
 * signed-in session, never from a request body, query string or header.
 */
@Component
public class CurrentUser {

	/** The signed-in user's id. Throws (401) if nobody is signed in. */
	public UUID id() {
		return find().map(AuthenticatedUser::id)
				.orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Not signed in"));
	}

	public static Optional<AuthenticatedUser> find() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof AuthenticatedUser user) {
			return Optional.of(user);
		}
		return Optional.empty();
	}
}
