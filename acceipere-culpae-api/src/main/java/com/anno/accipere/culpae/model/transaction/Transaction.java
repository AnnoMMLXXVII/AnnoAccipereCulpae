package com.anno.accipere.culpae.model.transaction;

import java.math.BigDecimal;

import com.anno.accipere.culpae.expenses.constants.TAX_UNITS;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity(name = "transaction")
@ToString
/**
 * Object that will be inserted in the database
 */
public class Transaction {

	@Id
	@GeneratedValue(strategy = GenerationType.SEQUENCE)
	private Long transactionId;
//	@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "MM-dd-yyyy")
//	private Date date;
	private String date;
	private String description;
	private BigDecimal itemPrice;
	private Integer quantity;
	private String category;
	private String source;
	private BigDecimal amount;
	private Boolean isTaxed = false;
	private BigDecimal taxAmount = BigDecimal.ZERO;
	private String taxUnit = TAX_UNITS.DOLLAR.name();
}
