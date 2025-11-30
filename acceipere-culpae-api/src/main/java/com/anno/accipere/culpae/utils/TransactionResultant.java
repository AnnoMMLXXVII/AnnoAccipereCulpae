package com.anno.accipere.culpae.utils;

import java.util.Map;

public class TransactionResultant {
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
