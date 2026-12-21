package com.anno.accipere.culpae.model;

import java.math.BigDecimal;

import jakarta.annotation.Nonnull;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity(name = "TRANSACTION")
// Date index: CSV re-import looks up existing rows by date.
@Table(indexes = @Index(name = "IDX_TRANSACTION_DATE", columnList = "date"))
@ToString
/**
 * Object that will be inserted in the database
 */
public class Transaction {

	@Id
	@GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "transaction_seq")
	@SequenceGenerator(name = "transaction_seq", sequenceName = "transaction_seq", allocationSize = 50)
	@Column(name = "TRANSACTION_ID")
	private Long transactionId;
//	@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "MM-dd-yyyy")
//	private Date date;
	@Nonnull
	private String date;
	@Nonnull
	private String description;
	private BigDecimal itemPrice;
	private Integer quantity;
	@Nonnull
	private String category;
	@Nonnull
	private String source;
	/** Unit Price x Quantity, always computed server-side. */
	private BigDecimal amount;
}
