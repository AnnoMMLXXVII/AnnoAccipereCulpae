package com.anno.accipere.culpae.config;

import java.io.IOException;
import java.time.Duration;

import org.springframework.web.filter.OncePerRequestFilter;

import com.anno.accipere.culpae.auth.AuthController;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Ends a session 24 hours after sign-in however active it is (the idle limit of
 * 1 hour is the servlet session timeout). Runs before Spring Security reads the
 * session, so an expired session is simply not signed in (401).
 */
public class SessionLimitsFilter extends OncePerRequestFilter {

	private final long absoluteMillis;

	public SessionLimitsFilter(Duration absolute) {
		this.absoluteMillis = absolute.toMillis();
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		HttpSession session = request.getSession(false);
		if (session != null) {
			Object at = session.getAttribute(AuthController.SIGNED_IN_AT);
			if (at instanceof Long signedInAt && System.currentTimeMillis() - signedInAt > absoluteMillis) {
				session.invalidate();
			}
		}
		chain.doFilter(request, response);
	}
}
