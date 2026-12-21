package com.anno.accipere.culpae.response;

import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.anno.accipere.culpae.auth.AuthException;
import com.anno.accipere.culpae.config.RequestSizeLimitFilter;

/**
 * One error shape for every failure, and no internal details (stack traces,
 * SQL, class names) ever reach the caller. Full details are logged server-side.
 */
@RestControllerAdvice
public class ApiErrorHandler {

	private static final Logger logger = LogManager.getLogger(ApiErrorHandler.class);

	/** A single validation problem. {@code row} is 0-based; null for single-row requests. */
	public record FieldError(Integer row, String field, String message) {
	}

	public record ErrorBody(String error, List<FieldError> details) {
	}

	@ExceptionHandler(RequestValidationException.class)
	public ResponseEntity<ErrorBody> invalid(RequestValidationException ex) {
		return ResponseEntity.badRequest().body(new ErrorBody("Validation failed", ex.getErrors()));
	}

	@ExceptionHandler(AuthException.class)
	public ResponseEntity<ErrorBody> auth(AuthException ex) {
		return ResponseEntity.status(ex.getStatus()).body(new ErrorBody(ex.getMessage(), List.of()));
	}

	@ExceptionHandler(AuthenticationException.class)
	public ResponseEntity<ErrorBody> notSignedIn(AuthenticationException ex) {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorBody("Sign in required", List.of()));
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class })
	public ResponseEntity<ErrorBody> unreadable(Exception ex) {
		for (Throwable t = ex; t != null; t = t.getCause()) {
			if (t instanceof RequestSizeLimitFilter.TooLargeException) {
				return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
						.body(new ErrorBody("Request body is too large", List.of()));
			}
		}
		logger.debug("Unreadable request: {}", ex.getMessage());
		return ResponseEntity.badRequest()
				.body(new ErrorBody("Request body or parameter is malformed or has the wrong type", List.of()));
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	public ResponseEntity<ErrorBody> mediaType(Exception ex) {
		return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
				.body(new ErrorBody("Content-Type must be application/json", List.of()));
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<ErrorBody> method(Exception ex) {
		return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(new ErrorBody("Method not allowed", List.of()));
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<ErrorBody> notFound(Exception ex) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorBody("Not found", List.of()));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorBody> unexpected(Exception ex) {
		logger.error("Unhandled error", ex);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(new ErrorBody("Unexpected server error", List.of()));
	}

}
