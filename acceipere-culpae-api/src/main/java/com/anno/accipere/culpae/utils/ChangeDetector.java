package com.anno.accipere.culpae.utils;

import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public class ChangeDetector {
	private Boolean updatedDetected = Boolean.FALSE;

	protected ChangeDetector() {
		this.updatedDetected = Boolean.FALSE;
	}

}
