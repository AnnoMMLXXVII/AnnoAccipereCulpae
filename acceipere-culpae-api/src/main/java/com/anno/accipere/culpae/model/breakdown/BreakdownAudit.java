package com.anno.accipere.culpae.model.breakdown;

import java.math.BigDecimal;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
	private BREAKDOWN_TYPES type;

	@Column(name = "TRANSACTION_ID")
//	@JoinColumn(table = "TRANSACTION", name = "TRANSACTION_ID", foreignKey = @ForeignKey(name = "TRANSACTION_ID"))
	private Long transactionId;

}
