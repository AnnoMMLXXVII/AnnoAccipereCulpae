package com.anno.accipere.culpae.expenses.constants;

import lombok.Getter;

@Getter
public enum TAX_UNITS {
	PERCENTAGE("%"), DOLLAR("$");

	private final String unitSymbol;

	TAX_UNITS(String unitSymbol) {
		this.unitSymbol = unitSymbol;
	}

	public Object getValue() {
		return this;
	}

	public String getText() {
		return unitSymbol;
	}
}