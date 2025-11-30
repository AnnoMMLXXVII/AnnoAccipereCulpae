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
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.utils.TransactionsUtility.OccurrenceDeterminant;

public class BreakdownsUtility {

	private static final Logger logger = LogManager.getLogger(BreakdownsUtility.class);

	/**
	 * Each Transaction will create 4 audit rows
	 * 
	 * @param transaction
	 * @return
	 */
	public static List<BreakdownAudit> buildBreakdownAuditObjects(Transaction transaction) {
		List<BreakdownAudit> breakdowns = Collections.synchronizedList(new ArrayList<>());
		Arrays.asList(BREAKDOWN_TYPES.values()).forEach(e -> {
			breakdowns.add(transactionToAudit(transaction, e));
		});
		return breakdowns;
	}

	public static Breakdown auditToBreakdown(BreakdownAudit audit) {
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
		audit.setAverage(audit.getTotal().divide(new BigDecimal(audit.getOccurrence())
				.setScale(TransactionsUtility.DEFAULT_SCALE, RoundingMode.HALF_UP)));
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

	public static Breakdown updateBreakdownWhereByBreakdownType(Breakdown existing, Breakdown incoming) {
		return switch (incoming.getType()) {
		case CATEGORY -> updateBreakdownWhereTypeIsCategory(existing, incoming);
		case DESCRIPTION -> updateBreakdownWhereTypeIsDescription(existing, incoming);
		case MONTHLY -> updateBreakdownWhereTypeIsMonthly(existing, incoming);
		case SOURCE -> updateBreakdownWhereTypeIsSource(existing, incoming);
		default -> throw new IllegalArgumentException("Unexpected value: " + incoming.getType());
		};
	}

	public static Breakdown copyBreakdown(Breakdown existing) {
		Breakdown breakdown = new Breakdown();
		breakdown.setKey(existing.getKey());
		breakdown.setOccurrence(existing.getOccurrence());
		breakdown.setTotal(existing.getTotal());
		breakdown.setType(existing.getType());
		breakdown.setAverage(existing.getAverage());
		return breakdown;
	}

	public static BreakdownKey toBreakdownKey(Breakdown breakdown) {
		return new BreakdownKey(breakdown.getKey(), breakdown.getType());
	}

	public static class BreakdownKey {
		private String key;
		private BREAKDOWN_TYPES type;

		public BreakdownKey(String key, BREAKDOWN_TYPES type) {
			super();
			this.key = key;
			this.type = type;
		}

		public String getKey() {
			return key;
		}

		public BREAKDOWN_TYPES getType() {
			return type;
		}

	}

	private static Breakdown updateBreakdownWhereTypeIsDescription(Breakdown existing, Breakdown incoming) {
		incrementOccurrence(existing, incoming);
		incrementTotal(existing, incoming);
		recalculateAverage(existing);
		return existing;
	}

	private static Breakdown updateBreakdownWhereTypeIsCategory(Breakdown existing, Breakdown incoming) {
		incrementOccurrence(existing, incoming);
		incrementTotal(existing, incoming);
		recalculateAverage(existing);
		return existing;
	}

	private static Breakdown updateBreakdownWhereTypeIsSource(Breakdown existing, Breakdown incoming) {
		if (breakdownsAreEqual(existing, incoming)) {
			Integer current = existing.getOccurrence();
			existing.setOccurrence(Math.addExact(current, incoming.getOccurrence()));
//			logger.info("{} occurence was updated", breakdown.getKey());
		}
		incrementTotal(existing, incoming);
		recalculateAverage(existing);
		return existing;
	}

	private static Breakdown updateBreakdownWhereTypeIsMonthly(Breakdown existing, Breakdown incoming) {
		incrementOccurrence(existing, incoming);
		incrementTotal(existing, incoming);
		recalculateAverage(existing);
		return existing;
	}

	/**
	 * Increments currentBreakdown by 1
	 * 
	 * @param existing
	 * @param incoming
	 * @return
	 */
	private static Breakdown incrementOccurrence(Breakdown existing, Breakdown incoming) {
		if (breakdownsAreEqual(existing, incoming)) {
			Integer current = existing.getOccurrence();
			existing.setOccurrence(Math.addExact(current, incoming.getOccurrence()));
//			logger.debug("{} occurence was updated", breakdown.getKey());
		}
		return existing;
	}

	private static Breakdown incrementTotal(Breakdown existing, Breakdown incoming) {
		if (breakdownsAreEqual(existing, incoming)) {
			BigDecimal currentTotal = existing.getTotal();
			Integer incomingOccurrence = incoming.getOccurrence(); // assuming existing has the most recent occurrence
			BigDecimal incomingTotal = incoming.getTotal();
			BigDecimal newTotal = incomingTotal.multiply(BigDecimal.valueOf(incomingOccurrence.doubleValue()))
					.setScale(TransactionsUtility.DEFAULT_SCALE, RoundingMode.HALF_UP);
			existing.setTotal(currentTotal.add(newTotal));
//			logger.debug("{} total was updated", breakdown.getKey());
		}
		return existing;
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
	private static Breakdown recalculateAverage(Breakdown breakdown) {
		Integer occurence = breakdown.getOccurrence();
		BigDecimal total = breakdown.getTotal();
		BigDecimal average = total.divide(new BigDecimal(occurence), TransactionsUtility.DEFAULT_SCALE,
				RoundingMode.HALF_UP);
		breakdown.setAverage(average);
//		logger.debug("{} average was updated", breakdown.getKey());
		return breakdown;
	}

	public static Integer preCalculateTwoBreakdownOccurences(Breakdown a, OccurrenceDeterminant b) {
		return Math.addExact(a.getOccurrence(), b.getOccurrenceChange());
	}

	public static boolean breakdownsAreEqual(BreakdownKey existing, BreakdownKey incoming) {
		return areKeysEqual(existing.getKey(), incoming.getKey())
				&& areTypesEqual(existing.getType(), incoming.getType());
	}

	public static boolean breakdownsAreEqual(Breakdown existing, Breakdown incoming) {
		return areKeysEqual(existing.getKey(), incoming.getKey())
				&& areTypesEqual(existing.getType(), incoming.getType());
	}

	public static boolean areKeysEqual(String key, String key1) {
		return StringUtils.equalsIgnoreCase(key, key1);
	}

	public static boolean areTypesEqual(BREAKDOWN_TYPES type, BREAKDOWN_TYPES type1) {
		return Objects.equals(type, type1);
	}
}
