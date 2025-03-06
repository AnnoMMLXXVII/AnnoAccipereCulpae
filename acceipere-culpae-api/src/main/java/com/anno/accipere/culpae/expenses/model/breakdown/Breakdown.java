package com.anno.accipere.culpae.expenses.model.breakdown;

import java.math.BigDecimal;

public interface Breakdown {
	String getBreakdownKey();

	Integer getOccurrence();

	BigDecimal getTotal();

	BigDecimal getAverage();

}
