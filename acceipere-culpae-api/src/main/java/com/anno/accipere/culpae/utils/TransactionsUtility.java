package com.anno.accipere.culpae.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.anno.accipere.culpae.expenses.constants.TAX_UNITS;
import com.anno.accipere.culpae.model.transaction.Transaction;
import com.anno.accipere.culpae.pojo.transaction.TransactionRequestObject;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Static methods to perform calculations
 */
public class TransactionsUtility {

	private static BigDecimal MA_TAX_PERCENTAGE = BigDecimal.valueOf(6.25);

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
		if (t.getIsTaxed() == null) {
			t.setIsTaxed(Boolean.FALSE);
		}
		if (t.getIsTaxed().equals(Boolean.FALSE)) {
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

	public static boolean prehandleUpdateTransaction(Transaction existingTransaction, Transaction newTransactionData) {
		boolean updated = false;
		if (!newTransactionData.getDate().equals(existingTransaction.getDate())) {
			existingTransaction.setDate(newTransactionData.getDate());
			updated = true;
		}
		if (!newTransactionData.getDescription().equals(existingTransaction.getDescription())) {
			existingTransaction.setDescription(newTransactionData.getDescription());
			updated = true;
		}
		if (!newTransactionData.getItemPrice().equals(existingTransaction.getItemPrice())) {
			existingTransaction.setItemPrice(newTransactionData.getItemPrice());
			updated = true;
		}
		if (!newTransactionData.getQuantity().equals(existingTransaction.getQuantity())) {
			existingTransaction.setQuantity(newTransactionData.getQuantity());
			updated = true;
		}
		if (!newTransactionData.getCategory().equals(existingTransaction.getCategory())) {
			existingTransaction.setCategory(newTransactionData.getCategory());
			updated = true;
		}
		if (!newTransactionData.getIsTaxed().equals(existingTransaction.getIsTaxed())) {
			existingTransaction.setIsTaxed(newTransactionData.getIsTaxed());
			updated = true;
		}
		if (!newTransactionData.getSource().equals(existingTransaction.getSource())) {
			existingTransaction.setSource(newTransactionData.getSource());
			updated = true;
		}
		if (!newTransactionData.getTaxAmount().equals(existingTransaction.getTaxAmount())) {
			existingTransaction.setTaxAmount(newTransactionData.getTaxAmount());
			updated = true;
		}
		if (!newTransactionData.getAmount().equals(existingTransaction.getAmount())) {
			existingTransaction.setAmount(newTransactionData.getAmount());
			updated = true;
		}
		if (!newTransactionData.getTaxUnit().equals(existingTransaction.getTaxUnit())) {
			existingTransaction.setTaxUnit(newTransactionData.getTaxUnit());
			updated = true;
		}
		return updated;
	}

}
