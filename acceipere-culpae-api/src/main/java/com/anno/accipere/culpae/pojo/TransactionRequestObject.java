package com.anno.accipere.culpae.pojo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

import com.anno.accipere.culpae.utils.TransactionsUtility;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonSetter;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Raw Request Object<br>
 * Excludes amount field
 */
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
public class TransactionRequestObject {

	@JsonAlias("date")
	private String date;
	@JsonAlias("description")
	private String description;
	@JsonAlias("price")
	private BigDecimal itemPrice;
	@JsonAlias("quantity")
	private Integer quantity;
	private String category;
	private String source;
	@JsonAlias("taxed")
	private Boolean taxed;
	private BigDecimal taxAmount;

	@JsonSetter("date")
	public void setDate(String date) {
		if (Objects.isNull(date) || date.trim().isEmpty()) {
			this.date = LocalDate.now()
					.format(DateTimeFormatter.ofPattern(TransactionsUtility.TRANSACTION_REQUEST_DATE_FORMAT));
		} else {
			this.date = date;
		}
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

}
