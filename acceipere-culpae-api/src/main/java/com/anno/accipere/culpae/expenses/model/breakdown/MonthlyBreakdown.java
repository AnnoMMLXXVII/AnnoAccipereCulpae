package com.anno.accipere.culpae.expenses.model.breakdown;

import java.math.BigDecimal;

import com.anno.accipere.culpae.model.transaction.Transaction;

import jakarta.persistence.Entity;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity(name = "monthly_breakdown")
public class MonthlyBreakdown implements Breakdown {
	@Id
	private String month;
	private Integer occurrence;
	private BigDecimal total;
	private BigDecimal average;
	private BigDecimal monthlyBudget; // money left to spend this month
	@ManyToOne // monthly can have many but can only exist once in the transaction table
	@JoinColumn(name = "transactionId", foreignKey = @ForeignKey(name = "transactionId"))
	private Transaction transactionId;

	@Override
	public String getBreakdownKey() {
		return month;
	}
}
