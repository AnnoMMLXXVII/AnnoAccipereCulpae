package com.anno.accipere.culpae.pojo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Objects;

import com.anno.accipere.culpae.utils.TransactionsUtility;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Raw Request Object<br>
 * Excludes amount field: Amount is always computed server-side (Unit Price *
 * Quantity, plus tax when taxed) and can never be set by the caller.
 * <p>
 * Validation rules mirror the grid spec:
 * <ul>
 * <li>Date: MM/dd/yyyy and a real calendar date (no 02/30)</li>
 * <li>Description: required, at most 250 characters</li>
 * <li>Quantity: whole number, defaults to 1</li>
 * <li>Unit Price: required, not negative, at most 2 decimal places</li>
 * <li>Source and Category: required, free text (user-extensible), at most 100
 * characters</li>
 * </ul>
 */
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
public class TransactionRequestObject {

	public static final int DESCRIPTION_MAX = 250;
	public static final int LABEL_MAX = 100;
	public static final int QUANTITY_MAX = 100_000;

	private static final DateTimeFormatter STRICT_DATE = DateTimeFormatter.ofPattern("MM/dd/uuuu")
			.withResolverStyle(ResolverStyle.STRICT);

	@NotBlank(message = "date is required (MM/dd/yyyy)")
	@JsonAlias("date")
	private String date = today();

	@NotBlank(message = "description is required")
	@Size(max = DESCRIPTION_MAX, message = "description must be at most " + DESCRIPTION_MAX + " characters")
	@JsonAlias("description")
	private String description;

	@NotNull(message = "price is required")
	@DecimalMin(value = "0.00", message = "price cannot be negative")
	@Digits(integer = 10, fraction = 2, message = "price must have at most 2 decimal places")
	@JsonAlias("price")
	private BigDecimal itemPrice;

	@NotNull(message = "quantity is required")
	@Min(value = 1, message = "quantity must be at least 1")
	@Max(value = QUANTITY_MAX, message = "quantity is too large")
	@JsonAlias("quantity")
	private Integer quantity = 1;

	@NotBlank(message = "category is required")
	@Size(max = LABEL_MAX, message = "category must be at most " + LABEL_MAX + " characters")
	private String category;

	@NotBlank(message = "source is required")
	@Size(max = LABEL_MAX, message = "source must be at most " + LABEL_MAX + " characters")
	private String source;

	@JsonAlias("taxed")
	private Boolean taxed = Boolean.FALSE;
	private BigDecimal taxAmount = BigDecimal.ZERO;

	private static String today() {
		return LocalDate.now().format(DateTimeFormatter.ofPattern(TransactionsUtility.TRANSACTION_REQUEST_DATE_FORMAT));
	}

	@JsonSetter("date")
	public void setDate(String date) {
		if (Objects.isNull(date) || date.trim().isEmpty()) {
			this.date = today();
		} else {
			this.date = date.trim();
		}
	}

	/** Missing or null quantity defaults to 1, per the grid spec. */
	@JsonSetter("quantity")
	public void setQuantity(Integer quantity) {
		this.quantity = Objects.isNull(quantity) ? Integer.valueOf(1) : quantity;
	}

	@JsonSetter("isTaxed")
	public void setTaxed(Boolean isTaxed) {
		if (Objects.isNull(isTaxed)) {
			this.taxed = Boolean.FALSE;
			this.taxAmount = BigDecimal.ZERO;
		} else {
			this.taxed = isTaxed;
			if (!isTaxed.booleanValue()) {
				this.taxAmount = BigDecimal.ZERO;
			}
		}
	}

	/** Rejects dates that match the shape but do not exist, e.g. 02/30/2025. */
	@JsonIgnore
	@AssertTrue(message = "date must be a real date in MM/dd/yyyy format")
	public boolean isDateValid() {
		if (Objects.isNull(date) || date.isBlank()) {
			return true; // reported by @NotBlank
		}
		try {
			LocalDate.parse(date, STRICT_DATE);
			return true;
		} catch (DateTimeParseException e) {
			return false;
		}
	}

}
