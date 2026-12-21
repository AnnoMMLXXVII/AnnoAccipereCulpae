package com.anno.accipere.culpae.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.Transaction;

/**
 * Helpers for breakdown rows. The add/reverse logic and the audit ledger live in
 * {@link com.anno.accipere.culpae.facade.BreakdownFacade}.
 */
public class BreakdownsUtility {

	private BreakdownsUtility() {
	}

	/** The breakdown key a transaction counts towards for each breakdown type. */
	public static String builderBreakdownKey(Transaction transaction, BREAKDOWN_TYPES type) {
		return switch (type) {
		case CATEGORY -> transaction.getCategory();
		case DESCRIPTION -> transaction.getDescription();
		case MONTHLY -> ExpenseUtility.getMonthName(transaction.getDate());
		case SOURCE -> transaction.getSource();
		};
	}

	/** average = total / occurrence, rounded to cents. Occurrence must be above 0. */
	public static Breakdown recalculateAverage(Breakdown breakdown) {
		breakdown.setAverage(breakdown.getTotal().divide(new BigDecimal(breakdown.getOccurrence()),
				TransactionsUtility.DEFAULT_SCALE, RoundingMode.HALF_UP));
		return breakdown;
	}
}
