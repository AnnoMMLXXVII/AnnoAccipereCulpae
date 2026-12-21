package com.anno.accipere.culpae.model;

import java.io.Serializable;
import java.util.UUID;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Primary key of a breakdown row: the owner, the key text AND its type. With the key alone,
 * a category and a description that share a name (e.g. "Rent" in the sample
 * data) overwrote each other's totals.
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class BreakdownId implements Serializable {
	private static final long serialVersionUID = 1L;
	private UUID userId;
	private String key;
	private BREAKDOWN_TYPES type;
}
