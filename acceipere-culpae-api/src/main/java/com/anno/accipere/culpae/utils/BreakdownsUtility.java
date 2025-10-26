package com.anno.accipere.culpae.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.model.breakdown.Breakdown;
import com.anno.accipere.culpae.model.breakdown.BreakdownAudit;
import com.anno.accipere.culpae.model.transaction.Transaction;

public class BreakdownsUtility {

	private static final Logger logger = LogManager.getLogger(BreakdownsUtility.class);

	/**
	 * Each Transaction will create 4 audit rows
	 * 
	 * @param transaction
	 * @return
	 */
	public synchronized static List<BreakdownAudit> buildBreakdownObjects(Transaction transaction) {
		List<BreakdownAudit> breakdowns = Collections.synchronizedList(new ArrayList<>());
		Arrays.asList(BREAKDOWN_TYPES.values()).forEach(e -> {
			breakdowns.add(transactionToAudit(transaction, e));
		});
		return breakdowns;
	}

	public synchronized static Breakdown auditToBreakdown(BreakdownAudit audit) {
		Breakdown breakdown = new Breakdown();
		breakdown.setKey(audit.getKey());
		breakdown.setOccurrence(audit.getOccurrence());
		breakdown.setTotal(audit.getTotal());
		breakdown.setType(audit.getType());
		breakdown.setAverage(audit.getAverage());
		return breakdown;
	}

	public static BreakdownAudit transactionToAudit(Transaction transaction, BREAKDOWN_TYPES type) {
		BreakdownAudit audit = new BreakdownAudit();
		audit.setKey(builderBreakdownKey(transaction, type));
		audit.setOccurrence(transaction.getQuantity());
		audit.setTotal(transaction.getAmount());
		audit.setType(type);
		audit.setTransactionId(transaction.getTransactionId());
		audit.setAverage(
				audit.getTotal().divide(new BigDecimal(audit.getOccurrence()).setScale(2, RoundingMode.HALF_UP)));
		return audit;
	}

	public static String builderBreakdownKey(Transaction transaction, BREAKDOWN_TYPES type) {
		return switch (type) {
		case CATEGORY -> transaction.getCategory();
		case DESCRIPTION -> transaction.getDescription();
		case MONTHLY -> ExpenseUtility.getMonthName(transaction.getDate());
		case SOURCE -> transaction.getSource();
		default -> throw new IllegalArgumentException("Unexpected value: " + type);
		};
	}

	public static Breakdown updateBreakdownWhereByBreakdownType(Breakdown breakdown, Breakdown newBreakdown) {
		return switch (newBreakdown.getType()) {
		case CATEGORY -> updateBreakdownWhereTypeIsCategory(breakdown, newBreakdown);
		case DESCRIPTION -> updateBreakdownWhereTypeIsDescription(breakdown, newBreakdown);
		case MONTHLY -> updateBreakdownWhereTypeIsMonthly(breakdown, newBreakdown);
		case SOURCE -> updateBreakdownWhereTypeIsSource(breakdown, newBreakdown);
		default -> throw new IllegalArgumentException("Unexpected value: " + newBreakdown.getType());
		};
	}

	public static Breakdown updateBreakdownWhereTypeIsDescription(Breakdown breakdown, Breakdown newBreakdown) {
		incrementOccurrence(breakdown, newBreakdown);
		incrementTotal(breakdown, newBreakdown);
		recalculateAverage(breakdown);
		return breakdown;
	}

	public static Breakdown updateBreakdownWhereTypeIsCategory(Breakdown breakdown, Breakdown newBreakdown) {
		incrementOccurrence(breakdown, newBreakdown);
		incrementTotal(breakdown, newBreakdown);
		recalculateAverage(breakdown);
		return breakdown;
	}

	public static Breakdown updateBreakdownWhereTypeIsSource(Breakdown breakdown, Breakdown newBreakdown) {
		if (breakdownsAreEqual(breakdown, newBreakdown)) {
			Integer current = breakdown.getOccurrence();
			breakdown.setOccurrence(Math.addExact(current, 1));
//			logger.info("{} occurence was updated", breakdown.getKey());
		}
		incrementTotal(breakdown, newBreakdown);
		recalculateAverage(breakdown);
		return breakdown;
	}

	public static Breakdown updateBreakdownWhereTypeIsMonthly(Breakdown breakdown, Breakdown newBreakdown) {
		incrementOccurrence(breakdown, newBreakdown);
		incrementTotal(breakdown, newBreakdown);
		recalculateAverage(breakdown);
		return breakdown;
	}

	/**
	 * Increments currentBreakdown by 1
	 * 
	 * @param breakdown
	 * @param newBreakdown
	 * @return
	 */
	public static Breakdown incrementOccurrence(Breakdown breakdown, Breakdown newBreakdown) {
		if (breakdownsAreEqual(breakdown, newBreakdown)) {
			Integer current = breakdown.getOccurrence();
			breakdown.setOccurrence(Math.addExact(current, newBreakdown.getOccurrence()));
//			logger.debug("{} occurence was updated", breakdown.getKey());
		}
		return breakdown;
	}

	public static Breakdown incrementTotal(Breakdown breakdown, Breakdown newBreakdown) {
		if (breakdownsAreEqual(breakdown, newBreakdown)) {
			BigDecimal current = Objects.isNull(breakdown.getTotal()) ? BigDecimal.ZERO : breakdown.getTotal();
			BigDecimal incomingTotal = Objects.isNull(newBreakdown.getTotal()) ? BigDecimal.ZERO
					: newBreakdown.getTotal();
			BigDecimal total = current.add(incomingTotal).setScale(2, RoundingMode.HALF_UP);
			breakdown.setTotal(total);
//			logger.debug("{} total was updated", breakdown.getKey());
		}
		return breakdown;
	}

	/**
	 * 
	 * Assuming 'occurence' value is most up to date<br>
	 * Edge case when occurence and total are not the most recent values. Will need
	 * to ensure, {@link #incrementOccurrence(Breakdown, Breakdown)} and
	 * {@link #increaseTotal(Breakdown, Breakdown)} are called prior to this method
	 * call
	 * 
	 * @param breakdown
	 * @param newBreakdown
	 * @return
	 */
	public static Breakdown recalculateAverage(Breakdown breakdown) {
		Integer occurence = breakdown.getOccurrence();
		BigDecimal total = breakdown.getTotal();
		BigDecimal average = total.divide(new BigDecimal(occurence), 2, RoundingMode.HALF_UP);
		breakdown.setAverage(average);
//		logger.debug("{} average was updated", breakdown.getKey());
		return breakdown;
	}

	public static boolean breakdownsAreEqual(Breakdown breakdown, Breakdown newBreakdown) {
		return areKeysEqual(breakdown.getKey(), newBreakdown.getKey())
				&& areTypesEqual(breakdown.getType(), newBreakdown.getType());
	}

	public static boolean areKeysEqual(String key, String key1) {
		return StringUtils.equalsIgnoreCase(key, key1);
	}

	public static boolean areTypesEqual(BREAKDOWN_TYPES type, BREAKDOWN_TYPES type1) {
		return Objects.equals(type, type1);
	}
}
