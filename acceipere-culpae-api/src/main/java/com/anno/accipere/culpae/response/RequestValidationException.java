package com.anno.accipere.culpae.response;

import java.util.List;

/** Thrown when one or more rows of a request fail validation. Mapped to HTTP 400. */
public class RequestValidationException extends RuntimeException {
	private static final long serialVersionUID = 1L;
	private final transient List<ApiErrorHandler.FieldError> errors;

	public RequestValidationException(List<ApiErrorHandler.FieldError> errors) {
		super("Validation failed");
		this.errors = List.copyOf(errors);
	}

	public List<ApiErrorHandler.FieldError> getErrors() {
		return errors;
	}
}
