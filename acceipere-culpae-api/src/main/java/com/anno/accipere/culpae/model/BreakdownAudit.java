package com.anno.accipere.culpae.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.anno.accipere.culpae.utils.ApplicationConstants.CRUD_ACTIONS;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One signed change to one breakdown row. The audit table is a ledger:
 * <ul>
 * <li>ADD (new transaction): +quantity, +amount</li>
 * <li>DELETE (deleted transaction): -quantity, -amount</li>
 * <li>UPDATE (edited transaction): two rows per breakdown type, one with the old
 * values negated and one with the new values, sharing a {@code changeId}</li>
 * </ul>
 * Summing {@code occurrence} and {@code total} per (key, type) over all rows
 * therefore reproduces the BREAKDOWNS table, which makes the trail checkable.
 */
@Setter
@Getter
@NoArgsConstructor
@Entity(name = "BREAKDOWNS_AUDIT")
@Table(indexes = { @Index(name = "IDX_AUDIT_USER_TXN", columnList = "user_id, transaction_id"),
		@Index(name = "IDX_AUDIT_USER_CREATED", columnList = "user_id, created_at") })
public class BreakdownAudit {

	@Id()
	@GeneratedValue(strategy = GenerationType.UUID)
	private String auditId;

	/** Owner, copied from the transaction. Never sent to the client. */
	@JsonIgnore
	@Column(name = "USER_ID", nullable = false, updatable = false)
	private UUID userId;

	private String key;
	private Integer occurrence;
	private BigDecimal total;
	private BigDecimal average;
	@Enumerated(EnumType.STRING)
	private BREAKDOWN_TYPES type;
	@Enumerated(EnumType.STRING)
	private CRUD_ACTIONS action;
	@Column(name = "TRANSACTION_ID")
//	@JoinColumn(table = "TRANSACTION", name = "TRANSACTION_ID", foreignKey = @ForeignKey(name = "TRANSACTION_ID"))
	private Long transactionId;

	/** Groups every row written by one API call (an insert, an edit or a delete). */
	@Column(name = "CHANGE_ID", updatable = false)
	private String changeId;

	/** When the row was written. Set by the database layer and never changed. */
	@CreationTimestamp
	@Column(name = "CREATED_AT", updatable = false)
	private Instant createdAt;

}
