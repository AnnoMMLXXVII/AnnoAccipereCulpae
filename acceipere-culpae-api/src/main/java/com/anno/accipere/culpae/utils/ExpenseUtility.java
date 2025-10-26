package com.anno.accipere.culpae.utils;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Objects;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class ExpenseUtility {

	private static final Logger logger = LogManager.getLogger(ExpenseUtility.class);

	public synchronized static String getMonthName(String dateStr) {
		if (Objects.isNull(dateStr) || dateStr.isBlank())
			return null;
		try {
			LocalDate date = LocalDate.parse(dateStr.trim(), TransactionsUtility.getTransactionDateFormatter());
			return date.getMonth().name(); // e.g., "JANUARY"
		} catch (DateTimeParseException e) {
			logger.error("Failed to parse: {}", dateStr);
			return null;
		}
	}

}
