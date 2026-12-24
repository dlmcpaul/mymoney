package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;

import java.time.LocalDate;

/** One scheduled payment landing in the forecast account, with the balance straight after it. */
public record ForecastEvent(
		LocalDate date,
		String description,
		Money amount,
		Money balance,
		boolean overdue,
		boolean belowThreshold) {

	public boolean isIncoming() {
		return amount.isPositive();
	}
}
