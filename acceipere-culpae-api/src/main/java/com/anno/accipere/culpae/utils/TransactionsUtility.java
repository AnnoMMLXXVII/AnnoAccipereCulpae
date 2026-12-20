package com.anno.accipere.culpae.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.constants.TAX_UNITS;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Static methods to perform calculations
 */
public class TransactionsUtility {

	private static final BigDecimal MA_TAX_PERCENTAGE = BigDecimal.valueOf(6.25);
	public static final String TRANSACTION_REQUEST_DATE_FORMAT = "MM/dd/yyyy";
	public static final Integer DEFAULT_SCALE = 2;

	public static DateTimeFormatter getTransactionDateFormatter() {
		return DateTimeFormatter.ofPattern(TRANSACTION_REQUEST_DATE_FORMAT);
	}

	/**
	 * Unit Price * Quantity
	 * 
	 * @param quantity
	 * @param unitPrice
	 * @return
	 */
	public static BigDecimal calculateTotalAmount(int quantity, BigDecimal unitPrice) {
		return new BigDecimal(quantity).multiply(unitPrice).setScale(DEFAULT_SCALE, RoundingMode.HALF_UP);
	}

	/**
	 * unitPrice * 1.0625
	 * 
	 * @param unitPrice
	 * @return
	 */
	public static BigDecimal calculateMATaxAmount(BigDecimal unitPrice) {
		return unitPrice.multiply(MA_TAX_PERCENTAGE.divide(BigDecimal.valueOf(100))).setScale(DEFAULT_SCALE,
				RoundingMode.HALF_UP);
	}

	public static Transaction mapObjectToDTO(TransactionRequestObject object) {
		ObjectMapper mapper = new ObjectMapper();
		Transaction t = mapper.convertValue(object, Transaction.class);
		// Normalise free-text fields so "Chase " and "Chase" land in the same breakdown.
		t.setDescription(StringUtils.trim(t.getDescription()));
		t.setCategory(StringUtils.trim(t.getCategory()));
		t.setSource(StringUtils.trim(t.getSource()));
		t.setAmount(calculateTotalAmount(object.getQuantity(), object.getItemPrice()));
		if (Objects.isNull(t.getIsTaxed())) {
			t.setIsTaxed(Boolean.FALSE);
		}
		if (!t.getIsTaxed().booleanValue()) {
			t.setTaxAmount(BigDecimal.ZERO);
		} else {
			BigDecimal currentAmount = t.getAmount();
			BigDecimal taxAmt = calculateMATaxAmount(currentAmount);
			t.setTaxAmount(taxAmt);
			t.setAmount(currentAmount.add(t.getTaxAmount()).setScale(DEFAULT_SCALE, RoundingMode.HALF_UP));
		}
		t.setTaxUnit(TAX_UNITS.DOLLAR.name());
		return t;
	}

	/**
	 * Identity of a row for duplicate detection during CSV re-import. Two rows
	 * with the same date, description, unit price, quantity, category, source and
	 * taxed flag are treated as the same purchase. Text is compared
	 * case-insensitively and prices numerically (4.9 == 4.90).
	 */
	public static String duplicateSignature(Transaction t) {
		return String.join("\u0000",
				StringUtils.defaultString(t.getDate()).trim(),
				StringUtils.lowerCase(StringUtils.trim(t.getDescription())),
				Objects.isNull(t.getItemPrice()) ? "" : t.getItemPrice().stripTrailingZeros().toPlainString(),
				String.valueOf(t.getQuantity()),
				StringUtils.lowerCase(StringUtils.trim(t.getCategory())),
				StringUtils.lowerCase(StringUtils.trim(t.getSource())),
				String.valueOf(Boolean.TRUE.equals(t.getIsTaxed())));
	}

	/**
	 * Method to handle update changes prior to update action<br>
	 * 
	 * @param existing
	 * @param incoming
	 * @return
	 */
	public static TransactionResultant prehandleUpdateTransaction(Transaction existing, Transaction incoming) {
		ChangeDetector detector = new ChangeDetector();
		Map<String, OccurrenceDeterminant> mapper = prehandleTransactionBreakdownKeys(existing, incoming, detector);
		prehandleTransactionFields(existing, incoming, detector);
		return new TransactionResultant(detector, mapper);
	}

	/**
	 * Transaction fields, Date, Description, Category, Source need to be handled
	 * slightly different that the other fields<br>
	 * This is because the changes in these values will also apply to the existing
	 * Breakdown.BREAKDOWNS table<br>
	 * 
	 * Example: <br>
	 * Given situation <br>
	 * (existing.description is ABC && incoming.description is ABCD) <br>
	 * && Breakdown.BREAKDOWNS table has 1 occurrence of 'ABC' where the
	 * BreakdownType is DESCRIPTION. Since a change was detected, the current
	 * Breakdown.BREAKDOWNS table should update such the single occurrence of 'ABC'
	 * should be removed FROM the table and a new row is inserted for 'ABCD' where the
	 * BreakdwonType is DESCRIPTION<br>
	 * <br>
	 * <br>
	 * <br>
	 * Before BREAKDOWNS Table:<br>
//	 * @formatter:off
	 *	| key	| occurrence | total | average | type 		 |
	 *	| ABC 	| 1			 | 0.00  | 0.00	   | DESCRIPTION |
	 * Expected After BREAKDOWNS Table:<br>
	 *	| key	| occurrence | total | average | type 		 |
	 *	| ABCD 	| 1			 | 0.00  | 0.00	   | DESCRIPTION |
	 *<br>
	 * <b>Not Expected After BREAKDOWNS Table:<b><br>
	 *	| key	| occurrence | total | average | type 		 |
	 *  | ABC 	| 1			 | 0.00  | 0.00	   | DESCRIPTION |
	 *	| ABCD 	| 1			 | 0.00  | 0.00	   | DESCRIPTION |
	 * <br>
//	 * @formatter:on
	 *
	 * @param existing
	 * @param incoming
	 * @param detector
	 * @return
	 */
	private static Map<String, OccurrenceDeterminant> prehandleTransactionBreakdownKeys(Transaction existing,
			Transaction incoming, ChangeDetector detector) {
		Map<String, OccurrenceDeterminant> mapper = new HashMap<>();
		boolean localUpdate = false;
		// Date (assuming String)
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getDate, Transaction::setDate);
		updateChangedDetection(detector, localUpdate);
		updateOccurenceDetection(BREAKDOWN_TYPES.MONTHLY, ExpenseUtility.getMonthName(existing.getDate()), localUpdate,
				mapper);
		// Description
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getDescription, Transaction::setDescription);
		updateChangedDetection(detector, localUpdate);
		updateOccurenceDetection(BREAKDOWN_TYPES.DESCRIPTION, existing.getDescription(), localUpdate, mapper);
		// Category
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getCategory, Transaction::setCategory);
		updateChangedDetection(detector, localUpdate);
		updateOccurenceDetection(BREAKDOWN_TYPES.CATEGORY, existing.getCategory(), localUpdate, mapper);
		// Source
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getSource, Transaction::setSource);
		updateChangedDetection(detector, localUpdate);
		updateOccurenceDetection(BREAKDOWN_TYPES.SOURCE, existing.getSource(), localUpdate, mapper);
		return mapper;
	}

	private static void prehandleTransactionFields(Transaction existing, Transaction incoming,
			ChangeDetector detector) {
		boolean localUpdate = false;
		// ItemPrice (non-string — use equals)
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getItemPrice, Transaction::setItemPrice);
		updateChangedDetection(detector, localUpdate);
		// Quantity
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getQuantity, Transaction::setQuantity);
		updateChangedDetection(detector, localUpdate);
		// IsTaxed (boolean or wrapper — use equals)
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getIsTaxed, Transaction::setIsTaxed);
		updateChangedDetection(detector, localUpdate);
		// TaxAmount (numeric)
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getTaxAmount, Transaction::setTaxAmount);
		updateChangedDetection(detector, localUpdate);
		// Amount (numeric)
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getAmount, Transaction::setAmount);
		updateChangedDetection(detector, localUpdate);
		// TaxUnit (string)
		localUpdate = areValuesDifferent(incoming, existing, Transaction::getTaxUnit, Transaction::setTaxUnit);
		updateChangedDetection(detector, localUpdate);
	}

	/**
	 * Detetches if the values are different<br>
	 * Does not update reference
	 * 
	 * @param <T>
	 * @param newData
	 * @param existing
	 * @param getter
	 * @param setter
	 * @return
	 */
	private static <T> boolean areValuesDifferent(Transaction newData, Transaction existing,
			Function<Transaction, T> getter, BiConsumer<Transaction, T> setter) {
		T newValue = getter.apply(newData);
		T oldValue = getter.apply(existing);
		return !Objects.isNull(newValue) && !Objects.isNull(oldValue)
				&& !StringUtils.equalsIgnoreCase(newValue.toString(), oldValue.toString());
//		if (toUpdate) {
//			setter.accept(existing, newValue);
//		}
//		return toUpdate;
	}

	private static void updateChangedDetection(ChangeDetector detector, boolean detected) {
		if (detected) {
			detector.updateDetection(detected);
		}
	}

	/**
	 * Helper method to create occurrence mapping for the Transaction fields,
	 * specifically the ones that are the keys for the Breakdown table.
	 * 
	 * @param type
	 * @param key
	 * @param detected
	 * @param occurrenceMap
	 */
	private static void updateOccurenceDetection(BREAKDOWN_TYPES type, String key, boolean detected,
			Map<String, OccurrenceDeterminant> occurrenceMap) {
		if (detected) {
			occurrenceMap.put(key, new OccurrenceDeterminant(type, key, Integer.valueOf(-1)));
		} else {
			occurrenceMap.put(key, new OccurrenceDeterminant(type, key, Integer.valueOf(0)));
		}
	}

	public static class TransactionResultant {
		private ChangeDetector detector;
		private Map<String, OccurrenceDeterminant> occurenceMap;

		public TransactionResultant(ChangeDetector detector, Map<String, OccurrenceDeterminant> occurrenceMap) {
			super();
			this.detector = detector;
			this.occurenceMap = occurrenceMap;
		}

		public ChangeDetector getChangeDetector() {
			return detector;
		}

		public Map<String, OccurrenceDeterminant> getOccurenceDeterminant() {
			return occurenceMap;
		}

	}

	public static class ChangeDetector {
		private Boolean detected = null;

		protected ChangeDetector() {
			this.detected = Boolean.FALSE;
		}

		protected void updateDetection(boolean toChange) {
			detected = toChange;
		}

		public Boolean hasChangesBeenDetected() {
			return detected;
		}
	}

	/**
	 * Intermediary class that will determine the occurrence change for a breakdown
	 * update action
	 */
	public static class OccurrenceDeterminant {
		private BREAKDOWN_TYPES type;
		private String key;
		private Integer change;

		protected OccurrenceDeterminant(BREAKDOWN_TYPES type, String key, Integer change) {
			this.type = type;
			this.key = key;
			this.change = change;
		}

		public String getKey() {
			return key;
		}

		/**
		 * Returned value is -1 or 0.
		 * 
		 * @return
		 */
		public Integer getOccurrenceChange() {
			return this.change;
		}

		public BREAKDOWN_TYPES getType() {
			return this.type;
		}
	}

}
