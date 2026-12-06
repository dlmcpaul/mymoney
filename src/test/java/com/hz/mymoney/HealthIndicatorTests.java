package com.hz.mymoney;

import com.hz.mymoney.ui.models.HealthIndicator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HealthIndicatorTests {
	@Test
	void testHealthIndicatorNullAndZero() {
		HealthIndicator healthIndicatorNullAmount = new HealthIndicator("", "", null, BigDecimal.ONE, 0);
		HealthIndicator healthIndicatorNullDivisor = new HealthIndicator("", "", BigDecimal.ONE, null, 0);
		HealthIndicator healthIndicatorZeroDivisor = new HealthIndicator("", "", BigDecimal.ONE, BigDecimal.ZERO, 0);

		assertEquals(BigDecimal.ZERO, healthIndicatorNullAmount.ratio());
		assertEquals(BigDecimal.ZERO, healthIndicatorNullDivisor.ratio());
		assertEquals(BigDecimal.ZERO, healthIndicatorZeroDivisor.ratio());
	}

	@Test
	void testHealthIndicatorClampBetweenZeroAndOne() {
		HealthIndicator healthIndicatorRationOverOne = new HealthIndicator("", "", BigDecimal.ONE, new BigDecimal("0.5"), 0);
		HealthIndicator healthIndicatorRationBelowZero = new HealthIndicator("", "", BigDecimal.ONE, new BigDecimal("-0.5"), 0);

		assertEquals(BigDecimal.ONE, healthIndicatorRationOverOne.ratio());
		assertEquals(BigDecimal.ZERO, healthIndicatorRationBelowZero.ratio());
	}
}
