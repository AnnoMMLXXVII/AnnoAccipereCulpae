package com.anno.accipere.culpae.model;

import java.math.BigDecimal;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.utils.ApplicationConstants.CRUD_ACTIONS;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Setter
@Getter
@NoArgsConstructor
@Entity(name = "BREAKDOWNS_AUDIT")
public class BreakdownAudit {

	@Id()
	@GeneratedValue(strategy = GenerationType.UUID)
	private String auditId;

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

}
