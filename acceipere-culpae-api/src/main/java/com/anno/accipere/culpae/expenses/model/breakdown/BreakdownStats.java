package com.anno.accipere.culpae.expenses.model.breakdown;

import java.math.BigDecimal;

import com.anno.accipere.culpae.expenses.constants.BREAKDOWN_TYPES;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Setter
@Getter
@NoArgsConstructor
@Entity(name = "breakdown_stats")
@Inheritance(strategy = InheritanceType.JOINED) // Or SINGLE_TABLE or TABLE_PER_CLASS
public class BreakdownStats implements Stats<Breakdown> {

	@Id
	private String type;
	private Integer totalOccurence = BigDecimal.ZERO.intValue();
	private BigDecimal totalAmount = BigDecimal.ZERO;

	public BreakdownStats(BREAKDOWN_TYPES type) {
		this.type = type.name();
	}
}
