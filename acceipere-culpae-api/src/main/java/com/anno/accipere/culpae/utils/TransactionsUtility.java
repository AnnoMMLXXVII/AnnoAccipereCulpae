package com.anno.accipere.culpae.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;

import com.anno.accipere.culpae.constants.TAX_UNITS;
import com.anno.accipere.culpae.model.transaction.Transaction;
import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Static methods to perform calculations
 */
public class TransactionsUtility {

	private static final BigDecimal MA_TAX_PERCENTAGE = BigDecimal.valueOf(6.25);
	public static final String TRANSACTION_REQUEST_DATE_FORMAT = "MM/dd/yyyy";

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
		return new BigDecimal(quantity).multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
	}

	/**
	 * unitPrice * 1.0625
	 * 
	 * @param unitPrice
	 * @return
	 */
	public static BigDecimal calculateMATaxAmount(BigDecimal unitPrice) {
		return unitPrice.multiply(MA_TAX_PERCENTAGE.divide(BigDecimal.valueOf(100))).setScale(3, RoundingMode.HALF_UP);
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
			t.setAmount(currentAmount.add(t.getTaxAmount()).setScale(2, RoundingMode.HALF_UP));
		}
		t.setTaxUnit(TAX_UNITS.DOLLAR.name());
		return t;
	}

	public synchronized static boolean prehandleUpdateTransaction(Transaction existingTransaction,
			Transaction newTransactionData) {
		boolean updated = false;

		// Date (assuming String)
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getDate, Transaction::setDate);

		// Description
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getDescription,
				Transaction::setDescription);

		// ItemPrice (non-string — use equals)
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getItemPrice,
				Transaction::setItemPrice);

		// Quantity
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getQuantity,
				Transaction::setQuantity);

		// Category
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getCategory,
				Transaction::setCategory);
		// IsTaxed (boolean or wrapper — use equals)
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getIsTaxed,
				Transaction::setIsTaxed);

		// Source
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getSource,
				Transaction::setSource);

		// TaxAmount (numeric)
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getTaxAmount,
				Transaction::setTaxAmount);

		// Amount (numeric)
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getAmount,
				Transaction::setAmount);

		// TaxUnit (string)
		updated = updateIfChanged(newTransactionData, existingTransaction, Transaction::getTaxUnit,
				Transaction::setTaxUnit);

		return updated;
	}

	private static <T> boolean updateIfChanged(Transaction newData, Transaction existing,
			Function<Transaction, T> getter, BiConsumer<Transaction, T> setter) {
		T newValue = getter.apply(newData);
		T oldValue = getter.apply(existing);

		if (!Objects.isNull(newValue) && !Objects.isNull(oldValue)
				&& !StringUtils.equalsIgnoreCase(newValue.toString(), oldValue.toString())) {
			setter.accept(existing, newValue);
			return true;
		}
		return false;
	}

}
