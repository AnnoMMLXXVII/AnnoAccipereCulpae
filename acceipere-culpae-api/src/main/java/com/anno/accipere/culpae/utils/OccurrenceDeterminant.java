package com.anno.accipere.culpae.utils;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;

import lombok.Getter;

/**
 * Intermediary class that will determine the occurrence change for a breakdown
 * update action <br>
 * 
 * @author annommlxxvii
 * 
 */
@Getter
public class OccurrenceDeterminant {
	private BREAKDOWN_TYPES type;
	private String key;
	private Integer occurrenceChange;

	public OccurrenceDeterminant(BREAKDOWN_TYPES type, String key, Integer change) {
		this.type = type;
		this.key = key;
		this.occurrenceChange = change;
	}
}
