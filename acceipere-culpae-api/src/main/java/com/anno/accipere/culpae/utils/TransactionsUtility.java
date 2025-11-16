package com.anno.accipere.culpae.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;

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
	private static final Integer DEFAULT_SCALE = 2;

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

	public static TransactionChangeDetector prehandleUpdateTransaction(Transaction existingTransaction,
			Transaction newTransactionData) {
		TransactionChangeDetector tranactionUpdateDetector = new TransactionChangeDetector();
		boolean localUpdate = false;
		// Date (assuming String)
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getDate,
				Transaction::setDate);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// Description
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getDescription,
				Transaction::setDescription);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// ItemPrice (non-string — use equals)
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getItemPrice,
				Transaction::setItemPrice);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// Quantity
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getQuantity,
				Transaction::setQuantity);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// Category
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getCategory,
				Transaction::setCategory);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// IsTaxed (boolean or wrapper — use equals)
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getIsTaxed,
				Transaction::setIsTaxed);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// Source
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getSource,
				Transaction::setSource);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// TaxAmount (numeric)
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getTaxAmount,
				Transaction::setTaxAmount);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// Amount (numeric)
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getAmount,
				Transaction::setAmount);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		// TaxUnit (string)
		localUpdate = updateIfChanged(newTransactionData, existingTransaction, Transaction::getTaxUnit,
				Transaction::setTaxUnit);
		updateChangedDetection(tranactionUpdateDetector, localUpdate);
		return tranactionUpdateDetector;
	}

	private static <T> boolean updateIfChanged(Transaction newData, Transaction existing,
			Function<Transaction, T> getter, BiConsumer<Transaction, T> setter) {
		T newValue = getter.apply(newData);
		T oldValue = getter.apply(existing);
		boolean toUpdate = !Objects.isNull(newValue) && !Objects.isNull(oldValue)
				&& !StringUtils.equalsIgnoreCase(newValue.toString(), oldValue.toString());
		if (toUpdate) {
			setter.accept(existing, newValue);
		}
		return toUpdate;
	}

	private static void updateChangedDetection(TransactionChangeDetector transactiondDetector, boolean changeDetected) {
		if (changeDetected) {
			transactiondDetector.updateIfChangeHasBeenDetected(changeDetected);
		}
	}

	public static class TransactionChangeDetector {
		private Boolean changeDetected = null;

		protected TransactionChangeDetector() {
			this.changeDetected = Boolean.FALSE;
		}

		protected void updateIfChangeHasBeenDetected(boolean toChange) {
			changeDetected = toChange;
		}

		public Boolean hasTransactionChanged() {
			return changeDetected;
		}

	}

}
