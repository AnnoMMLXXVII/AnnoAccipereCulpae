package com.anno.accipere.culpae.model.breakdown;

import java.math.BigDecimal;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;

import jakarta.annotation.Nonnull;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Setter
@Getter
@NoArgsConstructor
@Entity(name = "BREAKDOWNS")
public class Breakdown {
	@Id
	@Nonnull
	private String key;
	private Integer occurrence;
	private BigDecimal total;
	private BigDecimal average;
	private BREAKDOWN_TYPES type;
	
//	private BigDecimal monthlyBudget; // money left to spend this month

}
