package com.anno.accipere.culpae.auth;

import org.springframework.http.HttpStatus;

/** A sign-up or sign-in failure with a safe, generic message for the caller. */
public class AuthException extends RuntimeException {
	private static final long serialVersionUID = 1L;
	private final HttpStatus status;

	public AuthException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
