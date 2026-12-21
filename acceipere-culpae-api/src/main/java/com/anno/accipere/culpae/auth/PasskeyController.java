package com.anno.accipere.culpae.auth;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.anno.accipere.culpae.auth.AuthController.Me;
import com.anno.accipere.culpae.auth.PasskeyService.PasskeyView;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Passkey endpoints. Same session and CSRF rules as the rest of /auth. Request
 * and response bodies use the WebAuthn JSON forms (base64url fields), so the
 * browser side is PublicKeyCredential.parseCreationOptionsFromJSON /
 * parseRequestOptionsFromJSON and credential.toJSON().
 */
@RestController
@RequestMapping(value = "auth/passkeys")
public class PasskeyController {

	public record RegisterRequest(JsonNode credential, String label) {
	}

	public record LoginRequest(JsonNode credential) {
	}

	private final PasskeyService passkeys;
	private final SessionStarter sessionStarter;

	public PasskeyController(PasskeyService passkeys, SessionStarter sessionStarter) {
		this.passkeys = passkeys;
		this.sessionStarter = sessionStarter;
	}

	private static AuthenticatedUser me() {
		return CurrentUser.find().orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED, "Sign in required"));
	}

	@PostMapping(value = "/register/options", produces = MediaType.APPLICATION_JSON_VALUE)
	public Map<String, Object> registrationOptions(HttpServletRequest request) {
		return passkeys.registrationOptions(me(), request.getSession(false));
	}

	@PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<PasskeyView> register(@RequestBody RegisterRequest body, HttpServletRequest request) {
		String json = body.credential() == null ? null : body.credential().toString();
		PasskeyView saved = passkeys.register(me(), request.getSession(false), json, body.label());
		return ResponseEntity.status(HttpStatus.CREATED).body(saved);
	}

	@GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	public List<PasskeyView> list() {
		return passkeys.list(me().id());
	}

	/** 204, or 404 if the passkey isn't yours (or doesn't exist). */
	@DeleteMapping(value = "/{id}")
	public ResponseEntity<Void> delete(@PathVariable("id") UUID id) {
		return passkeys.delete(me().id(), id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
	}

	@PostMapping(value = "/login/options", produces = MediaType.APPLICATION_JSON_VALUE)
	public Map<String, Object> loginOptions(HttpServletRequest request) {
		return passkeys.loginOptions(request.getSession(true), request.getRemoteAddr());
	}

	/** Same answer and session as POST /auth/login. */
	@PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Me> signIn(@RequestBody LoginRequest body, HttpServletRequest request,
			HttpServletResponse response) {
		String json = body.credential() == null ? null : body.credential().toString();
		AuthenticatedUser user = passkeys.signIn(request.getSession(false), json, request.getRemoteAddr());
		sessionStarter.start(user, request, response);
		return ResponseEntity.ok(new Me(user.email()));
	}
}
