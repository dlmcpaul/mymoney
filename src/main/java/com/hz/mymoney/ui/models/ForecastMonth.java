package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;

import java.time.YearMonth;
import java.util.List;

public record ForecastMonth(
		YearMonth month,
		Money incoming,
		Money outgoing,
		Money closingBalance,
		boolean belowThreshold,
		List<ForecastEvent> events) {
}
