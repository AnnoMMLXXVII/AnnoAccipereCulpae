package com.anno.accipere.culpae.auth;

import java.time.Instant;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Starts a signed-in session the same way for every sign-in method (password
 * or passkey): a brand-new session id, the sign-in time for the 24-hour limit,
 * registration for "sign out everywhere", and a fresh CSRF token.
 */
@Component
public class SessionStarter {

	/** Session attribute: when the user signed in (epoch ms). */
	public static final String SIGNED_IN_AT = "auth.signedInAt";

	private final SecurityContextRepository contextRepository;
	private final SessionRegistry sessionRegistry;
	private final CsrfTokenRepository csrfRepository;

	public SessionStarter(SecurityContextRepository contextRepository, SessionRegistry sessionRegistry,
			CsrfTokenRepository csrfRepository) {
		this.contextRepository = contextRepository;
		this.sessionRegistry = sessionRegistry;
		this.csrfRepository = csrfRepository;
	}

	public void start(AuthenticatedUser user, HttpServletRequest request, HttpServletResponse response) {
		// New session on every sign-in, so a session id planted before sign-in is useless.
		HttpSession old = request.getSession(false);
		if (old != null) {
			old.invalidate();
		}
		HttpSession session = request.getSession(true);
		session.setAttribute(SIGNED_IN_AT, Instant.now().toEpochMilli());

		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null,
				List.of(new SimpleGrantedAuthority("ROLE_USER"))));
		SecurityContextHolder.setContext(context);
		contextRepository.saveContext(context, request, response);
		sessionRegistry.registerNewSession(session.getId(), user);

		// Fresh CSRF token too, so one seen before sign-in can't be reused.
		CsrfToken fresh = csrfRepository.generateToken(request);
		csrfRepository.saveToken(fresh, request, response);
	}
}
