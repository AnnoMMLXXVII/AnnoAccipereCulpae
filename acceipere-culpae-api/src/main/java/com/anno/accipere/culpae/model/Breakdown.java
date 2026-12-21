package com.anno.accipere.culpae.model;

import java.math.BigDecimal;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;

import jakarta.annotation.Nonnull;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Setter
@Getter
@NoArgsConstructor
@Entity(name = "BREAKDOWNS")
@IdClass(BreakdownId.class)
public class Breakdown {
	/** Owner. Part of the key, so two users can both have a "Rent" category. */
	@Id
	@JsonIgnore
	@Column(name = "USER_ID", nullable = false)
	private UUID userId;
	@Id
	@Nonnull
	private String key;
	private Integer occurrence;
	private BigDecimal total;
	private BigDecimal average;
	@Id
	@Enumerated(EnumType.STRING)
	private BREAKDOWN_TYPES type;
	
//	private BigDecimal monthlyBudget; // money left to spend this month

}
