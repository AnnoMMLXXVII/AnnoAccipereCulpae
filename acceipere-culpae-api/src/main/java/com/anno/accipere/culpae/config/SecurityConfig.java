package com.anno.accipere.culpae.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.util.StringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Who may call what.
 * <ul>
 * <li>Everything needs a signed-in user except sign-up, verification, sign-in,
 * the CSRF cookie and the health check. Deny by default.</li>
 * <li>Sessions are server-side; the browser only holds an HttpOnly, Secure
 * cookie. Idle limit 1 hour (server.servlet.session.timeout), absolute limit 24
 * hours ({@link SessionLimitsFilter}).</li>
 * <li>CSRF protection is on for every state-changing request, including
 * sign-in, using the cookie-to-header pattern Angular supports out of the box.</li>
 * <li>No form login, no HTTP Basic, no "remember me".</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	private static final String UNAUTHORIZED = "{\"error\":\"Sign in required\",\"details\":[]}";
	private static final String FORBIDDEN = "{\"error\":\"Forbidden\",\"details\":[]}";

	@Bean
	SecurityFilterChain api(HttpSecurity http, SecurityContextRepository contextRepository,
			CsrfTokenRepository csrfRepository, SessionRegistry sessionRegistry,
			@Value("${app.security.public-api-docs:false}") boolean publicApiDocs,
			@Value("${app.auth.session-absolute-timeout:PT24H}") Duration absoluteTimeout) throws Exception {
		// Before the session's sign-in is read, so a session past its 24 hours is simply signed out.
		http.addFilterBefore(new SessionLimitsFilter(absoluteTimeout), SecurityContextHolderFilter.class);
		http.authorizeHttpRequests(a -> {
			a.requestMatchers(HttpMethod.GET, "/auth/csrf", "/actuator/health").permitAll();
			a.requestMatchers(HttpMethod.POST, "/auth/signup", "/auth/verify", "/auth/login", "/auth/passkeys/login/options",
					"/auth/passkeys/login").permitAll();
			a.requestMatchers("/error").permitAll();
			if (publicApiDocs) {
				// Sandbox profile only (localhost, in-memory data).
				a.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll();
			}
			a.anyRequest().authenticated();
		});
		http.csrf(c -> c.csrfTokenRepository(csrfRepository).csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()));
		http.cors(Customizer.withDefaults());
		http.securityContext(c -> c.securityContextRepository(contextRepository));
		http.sessionManagement(s -> s.sessionFixation(f -> f.changeSessionId())
				.sessionConcurrency(c -> c.maximumSessions(-1).sessionRegistry(sessionRegistry)
						.expiredSessionStrategy(event -> write(event.getResponse(), HttpStatus.UNAUTHORIZED, UNAUTHORIZED))));
		http.logout(l -> l.logoutUrl("/auth/logout")
				.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
				.invalidateHttpSession(true)
				.clearAuthentication(true));
		http.exceptionHandling(e -> e
				.authenticationEntryPoint((req, res, ex) -> write(res, HttpStatus.UNAUTHORIZED, UNAUTHORIZED))
				.accessDeniedHandler((req, res, ex) -> write(res, HttpStatus.FORBIDDEN, FORBIDDEN)));
		http.formLogin(f -> f.disable());
		http.httpBasic(b -> b.disable());
		http.requestCache(r -> r.disable());
		http.headers(h -> {
			h.referrerPolicy(r -> r.policy(ReferrerPolicy.NO_REFERRER));
			h.frameOptions(f -> f.deny());
			if (!publicApiDocs) {
				// JSON API: nothing here should ever be rendered as a page or framed.
				h.contentSecurityPolicy(c -> c.policyDirectives("default-src 'none'; frame-ancestors 'none'"));
			}
		});
		return http.build();
	}

	/**
	 * Argon2id with the OWASP minimum: 19 MiB memory, 2 iterations, 1 lane,
	 * 16-byte salt, 32-byte hash. Each hash stores its own parameters, so they
	 * can be raised later and old hashes are upgraded at the next sign-in.
	 */
	@Bean
	PasswordEncoder passwordEncoder() {
		return new Argon2PasswordEncoder(16, 32, 1, 19 * 1024, 2);
	}

	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	/**
	 * CSRF token in a cookie that the SPA reads (so not HttpOnly) and sends back
	 * in the X-XSRF-TOKEN header. A cross-site page can't read the cookie, so it
	 * can't forge the header.
	 */
	@Bean
	CsrfTokenRepository csrfTokenRepository(@Value("${server.servlet.session.cookie.secure:true}") boolean secure,
			@Value("${app.csrf.cookie-name:XSRF-TOKEN}") String cookieName) {
		if (cookieName.startsWith("__Host-") && !secure) {
			throw new IllegalStateException("A __Host- CSRF cookie needs SESSION_COOKIE_SECURE=true");
		}
		CookieCsrfTokenRepository repo = CookieCsrfTokenRepository.withHttpOnlyFalse();
		// __Host- prefix: a sibling subdomain can't plant a token cookie of its own.
		repo.setCookieName(cookieName);
		repo.setCookieCustomizer(c -> c.secure(secure).sameSite("Strict").path("/"));
		return repo;
	}

	@Bean
	SessionRegistry sessionRegistry() {
		return new SessionRegistryImpl();
	}

	/** Lets the session registry forget sessions that time out or are invalidated. */
	@Bean
	HttpSessionEventPublisher httpSessionEventPublisher() {
		return new HttpSessionEventPublisher();
	}

	@Bean
	FilterRegistrationBean<RequestSizeLimitFilter> requestSizeLimitFilter(
			@Value("${app.request.max-body-bytes:4194304}") long maxBytes) {
		FilterRegistrationBean<RequestSizeLimitFilter> reg = new FilterRegistrationBean<>(new RequestSizeLimitFilter(maxBytes));
		reg.setOrder(Ordered.HIGHEST_PRECEDENCE);
		return reg;
	}

	private static void write(HttpServletResponse res, HttpStatus status, String body) throws IOException {
		res.setStatus(status.value());
		res.setContentType(MediaType.APPLICATION_JSON_VALUE);
		res.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
	}

	/**
	 * Spring Security's documented handler for single-page apps: accepts the raw
	 * token from the header (what Angular sends) and keeps BREACH protection for
	 * tokens rendered into responses.
	 */
	static final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {
		private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
		private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

		@Override
		public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
			this.xor.handle(request, response, csrfToken);
			// Load the token so the cookie is written on every response.
			csrfToken.get();
		}

		@Override
		public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
			String header = request.getHeader(csrfToken.getHeaderName());
			return (StringUtils.hasText(header) ? this.plain : this.xor).resolveCsrfTokenValue(request, csrfToken);
		}
	}
}
