package com.anno.accipere.culpae.expenses.model.breakdown;

import java.math.BigDecimal;

/**
 * Interface representing each accrued breakdown stats for each child breakdown
 */
public interface Stats<T> {
	public Integer getTotalOccurence();

	public BigDecimal getTotalAmount();

}
