package com.hz.mymoney.ui.models;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record HealthIndicator(String title, String subtitle, BigDecimal amount, BigDecimal divisor, int indicator) {

	private BigDecimal clampRatio(BigDecimal ratio) {
		if (ratio.compareTo(BigDecimal.ZERO) < 0) {
			return BigDecimal.ZERO;
		} else if (ratio.compareTo(BigDecimal.ONE) > 0) {
			return BigDecimal.ONE;
		} else {
			return ratio;
		}
	}

	public BigDecimal ratio() {
		if (amount == null || divisor == null || divisor.compareTo(BigDecimal.ZERO) == 0) {
			return BigDecimal.ZERO;
		}

		return clampRatio(amount.divide(divisor, RoundingMode.HALF_UP));

	}

	public String tag() {
		int current = ratio().multiply(BigDecimal.valueOf(100)).intValue();
		if (current == 100) {
			return "Excellent";
		}
		if (current < indicator) {
			return "Improve";
		} else {
			return "Good";
		}
	}

	public String tagColor() {
		return switch (tag()) {
			case "Good" -> "teal";
			case "Excellent" -> "green";
			default -> "red";
		};
	}
}
