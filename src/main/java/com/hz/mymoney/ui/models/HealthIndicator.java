package com.hz.mymoney.ui.models;

import java.math.BigDecimal;

public record HealthIndicator(String title, String subtitle, BigDecimal ratio, int indicator) {

	public HealthIndicator {
		ratio = ratio == null ? BigDecimal.ZERO : clampRatio(ratio);
	}

	private BigDecimal clampRatio(BigDecimal ratio) {
		return ratio.compareTo(BigDecimal.ONE) < 0 ? ratio : BigDecimal.ONE;
	}

	public String tag() {
		int current = ratio.multiply(BigDecimal.valueOf(100)).intValue();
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
