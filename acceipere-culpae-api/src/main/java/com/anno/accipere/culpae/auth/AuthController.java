package com.anno.accipere.culpae.auth;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Sign-up, verification and sign-in. Sign-out is handled by Spring Security
 * at POST /auth/logout (see SecurityConfig).
 * <p>
 * Every POST here needs the CSRF token: call GET /auth/csrf first, which sets
 * the XSRF-TOKEN cookie that Angular echoes back in the X-XSRF-TOKEN header.
 */
@RestController
@RequestMapping(value = "auth")
public class AuthController {

	/** Session attribute: when the user signed in (epoch ms), for the absolute session limit. */
	public static final String SIGNED_IN_AT = SessionStarter.SIGNED_IN_AT;

	public record SignUpRequest(String email, String password) {
	}

	public record SignInRequest(String email, String password) {
	}

	public record VerifyRequest(String token) {
	}

	public record Me(String email) {
	}

	private final AuthService auth;
	private final SessionRegistry sessionRegistry;
	private final SessionStarter sessionStarter;

	public AuthController(AuthService auth, SessionRegistry sessionRegistry, SessionStarter sessionStarter) {
		this.auth = auth;
		this.sessionRegistry = sessionRegistry;
		this.sessionStarter = sessionStarter;
	}

	/** Sets the CSRF cookie. The SPA calls this once before its first POST. */
	@GetMapping(value = "/csrf")
	public ResponseEntity<Void> csrf(CsrfToken token) {
		token.getToken(); // makes sure the cookie is written
		return ResponseEntity.noContent().build();
	}

	/** Always 202 "check your email", whether or not the address is registered. */
	@PostMapping(value = "/signup", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, String>> signUp(@RequestBody SignUpRequest body, HttpServletRequest request) {
		auth.signUp(body.email(), body.password(), request.getRemoteAddr());
		return ResponseEntity.status(HttpStatus.ACCEPTED)
				.body(Map.of("message", "If the address can be used, a verification link is on its way"));
	}

	@PostMapping(value = "/verify", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Void> verify(@RequestBody VerifyRequest body) {
		auth.verify(body.token());
		return ResponseEntity.noContent().build();
	}

	@PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Me> signIn(@RequestBody SignInRequest body, HttpServletRequest request,
			HttpServletResponse response) {
		AuthenticatedUser user = auth.signIn(body.email(), body.password(), request.getRemoteAddr());

		sessionStarter.start(user, request, response);
		return ResponseEntity.ok(new Me(user.email()));
	}

	@GetMapping(value = "/me", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Me> me() {
		return CurrentUser.find().map(u -> ResponseEntity.ok(new Me(u.email())))
				.orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
	}

	/** Signs out every session of this user, on every device, including this one. */
	@PostMapping(value = "/logout-all")
	public ResponseEntity<Void> signOutEverywhere(HttpServletRequest request) {
		CurrentUser.find().ifPresent(u -> sessionRegistry.getAllSessions(u, false).forEach(SessionInformation::expireNow));
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
		SecurityContextHolder.clearContext();
		return ResponseEntity.noContent().build();
	}
}
