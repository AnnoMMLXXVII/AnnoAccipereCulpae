package com.anno.accipere.culpae.controller;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;

import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.anno.accipere.culpae.response.ApiErrorHandler.FieldError;
import com.anno.accipere.culpae.response.RequestValidationException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

/**
 * Validates request rows and reports every problem with its row number, so a
 * CSV import can show the user exactly which lines to fix. A request with any
 * invalid row is rejected as a whole: nothing is saved.
 */
@Component
public class TransactionRequestValidator {

	/** Upper bound on rows per bulk request, to keep one request from exhausting memory. */
	public static final int MAX_ROWS = 5000;

	private final Validator validator;

	public TransactionRequestValidator(Validator validator) {
		this.validator = validator;
	}

	public void validateOne(TransactionRequestObject row) {
		if (Objects.isNull(row)) {
			throw new RequestValidationException(List.of(new FieldError(null, null, "request body is required")));
		}
		List<FieldError> errors = errorsFor(row, null);
		if (!errors.isEmpty()) {
			throw new RequestValidationException(errors);
		}
	}

	public void validateMany(TransactionRequestObject[] rows) {
		if (Objects.isNull(rows) || rows.length == 0) {
			throw new RequestValidationException(List.of(new FieldError(null, null, "at least one row is required")));
		}
		if (rows.length > MAX_ROWS) {
			throw new RequestValidationException(
					List.of(new FieldError(null, null, "at most " + MAX_ROWS + " rows per request")));
		}
		List<FieldError> errors = new ArrayList<>();
		for (int i = 0; i < rows.length; i++) {
			if (Objects.isNull(rows[i])) {
				errors.add(new FieldError(i, null, "row is empty"));
			} else {
				errors.addAll(errorsFor(rows[i], i));
			}
		}
		if (!errors.isEmpty()) {
			throw new RequestValidationException(errors);
		}
	}

	private List<FieldError> errorsFor(TransactionRequestObject row, Integer index) {
		return validator.validate(row).stream()
				.map(v -> new FieldError(index, fieldName(v), v.getMessage()))
				.sorted(Comparator.comparing(FieldError::field, Comparator.nullsFirst(String::compareTo)))
				.toList();
	}

	/** Report API field names (price, date) rather than Java ones (itemPrice, dateValid). */
	private static String fieldName(ConstraintViolation<?> v) {
		String path = v.getPropertyPath().toString();
		return switch (path) {
		case "itemPrice" -> "price";
		case "dateValid" -> "date";
		default -> path;
		};
	}
}
