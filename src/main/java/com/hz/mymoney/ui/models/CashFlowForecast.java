package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;

import java.time.LocalDate;
import java.util.List;

public record CashFlowForecast(
		String account,
		LocalDate startDate,
		LocalDate endDate,
		Money threshold,
		Money startBalance,
		Money lowestBalance,
		LocalDate lowestDate,
		Money endBalance,
		LocalDate firstBelowDate,
		LocalDate recoveredDate,
		List<ForecastEvent> events,
		List<ForecastMonth> months) {

	public Money netChange() {
		return endBalance.subtract(startBalance);
	}

	public boolean hasWarning() {
		return firstBelowDate != null;
	}

	public long overdueCount() {
		return events.stream().filter(ForecastEvent::overdue).count();
	}
}
