package com.anno.accipere.culpae.model;

import java.math.BigDecimal;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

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
// (user, date) index: every read is per user, and CSV re-import looks rows up by date.
@Table(indexes = @Index(name = "IDX_TRANSACTION_USER_DATE", columnList = "user_id, date"))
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
	/**
	 * Owner of the row. Always set by the server from the signed-in session, never
	 * read from a request, and never sent back to the client.
	 */
	@JsonIgnore
	@Column(name = "USER_ID", nullable = false, updatable = false)
	private UUID userId;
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
