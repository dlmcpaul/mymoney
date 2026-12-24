package com.hz.mymoney.ui.services;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.CashFlowForecast;
import com.hz.mymoney.ui.models.ForecastEvent;
import com.hz.mymoney.ui.models.ForecastMonth;
import com.hz.mymoney.ui.models.Journal;
import com.hz.mymoney.ui.models.ScheduledTransaction;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CashFlowForecastServiceTests {
	private static final LocalDate TODAY = LocalDate.of(2027, 1, 15);
	private static final String BANK = "Assets:Cash:Bank";
	private static final String OFFSET = "Assets:Cash:Offset";
	private static final String ALL = CashFlowForecastService.ALL_CASH_ACCOUNTS;
	private static final Money THRESHOLD = new Money("1000");

	private static ScheduledTransaction schedule(String description, LocalDate due, int every, String type, Journal... journals) {
		return new ScheduledTransaction(description, false, true, due, journals[0].amount().abs(), every, type, List.of(journals));
	}

	private static ScheduledTransaction bill(String description, LocalDate due, int every, String type, String amount) {
		return schedule(description, due, every, type,
				new Journal(description, BANK, new Money(amount).negate()),
				new Journal(description, "Expenses:Bills", new Money(amount)));
	}

	private static ScheduledTransaction pay(String description, LocalDate due, int every, String type, String amount) {
		return schedule(description, due, every, type,
				new Journal(description, BANK, new Money(amount)),
				new Journal(description, "Income:Employment:Salary", new Money(amount).negate()));
	}

	private static CashFlowForecast forecast(String account, String start, int months, ScheduledTransaction... schedules) {
		return CashFlowForecastService.calculate(account, new Money(start), List.of(schedules), TODAY, months, THRESHOLD);
	}

	private static List<LocalDate> dates(CashFlowForecast forecast) {
		return forecast.events().stream().map(ForecastEvent::date).toList();
	}

	@Test
	void withNoSchedulesTheBalanceStaysFlat() {
		CashFlowForecast result = forecast(BANK, "5000", 6);

		assertThat(result.events()).isEmpty();
		assertThat(result.startBalance()).isEqualTo(new Money("5000"));
		assertThat(result.endBalance()).isEqualTo(new Money("5000"));
		assertThat(result.lowestBalance()).isEqualTo(new Money("5000"));
		assertThat(result.lowestDate()).isEqualTo(TODAY);
		assertThat(result.netChange().isZero()).isTrue();
		assertThat(result.hasWarning()).isFalse();
		assertThat(result.startDate()).isEqualTo(TODAY);
		assertThat(result.endDate()).isEqualTo(LocalDate.of(2027, 7, 15));
	}

	@Test
	void monthsCoverEveryCalendarMonthInThePeriod() {
		CashFlowForecast result = forecast(BANK, "5000", 3);

		assertThat(result.months()).extracting(ForecastMonth::month)
				.containsExactly(YearMonth.of(2027, 1), YearMonth.of(2027, 2), YearMonth.of(2027, 3), YearMonth.of(2027, 4));
		assertThat(result.months()).allSatisfy(month -> {
			assertThat(month.events()).isEmpty();
			assertThat(month.closingBalance()).isEqualTo(new Money("5000"));
		});
	}

	@Test
	void monthlyBillRepeatsUntilTheEndDate() {
		CashFlowForecast result = forecast(BANK, "5000", 3, bill("Rent", TODAY.plusDays(5), 1, "m", "500"));

		assertThat(dates(result)).containsExactly(
				LocalDate.of(2027, 1, 20), LocalDate.of(2027, 2, 20), LocalDate.of(2027, 3, 20));
		assertThat(result.events()).extracting(ForecastEvent::balance)
				.containsExactly(new Money("4500"), new Money("4000"), new Money("3500"));
		assertThat(result.endBalance()).isEqualTo(new Money("3500"));
		assertThat(result.netChange()).isEqualTo(new Money("-1500"));
	}

	@Test
	void paymentOnTheEndDateIsIncluded() {
		CashFlowForecast result = forecast(BANK, "5000", 1, bill("Rent", TODAY, 1, "m", "100"));

		assertThat(dates(result)).containsExactly(TODAY, TODAY.plusMonths(1));
	}

	@Test
	void eachRecurrenceTypeAdvancesByItsUnit() {
		assertThat(dates(forecast(BANK, "5000", 1, bill("Daily", TODAY, 10, "d", "1"))))
				.containsExactly(TODAY, TODAY.plusDays(10), TODAY.plusDays(20), TODAY.plusDays(30));
		assertThat(dates(forecast(BANK, "5000", 1, bill("Fortnightly", TODAY, 2, "w", "1"))))
				.containsExactly(TODAY, TODAY.plusWeeks(2), TODAY.plusWeeks(4));
		assertThat(dates(forecast(BANK, "5000", 12, bill("Quarterly", TODAY, 3, "m", "1"))))
				.containsExactly(TODAY, TODAY.plusMonths(3), TODAY.plusMonths(6), TODAY.plusMonths(9), TODAY.plusMonths(12));
		assertThat(dates(forecast(BANK, "5000", 12, bill("Yearly", TODAY.plusDays(1), 1, "y", "1"))))
				.containsExactly(TODAY.plusDays(1));
	}

	@Test
	void uppercaseRecurrenceTypesAreAccepted() {
		assertThat(dates(forecast(BANK, "5000", 2, bill("Monthly", TODAY, 1, "M", "1"))))
				.containsExactly(TODAY, TODAY.plusMonths(1), TODAY.plusMonths(2));
		assertThat(dates(forecast(BANK, "5000", 1, bill("Weekly", TODAY, 2, "W", "1"))))
				.hasSize(3);
	}

	@Test
	void monthEndDatesDoNotDrift() {
		ScheduledTransaction bill = bill("Card", LocalDate.of(2027, 1, 31), 1, "m", "100");
		CashFlowForecast result = forecast(BANK, "5000", 4, bill);

		assertThat(dates(result)).containsExactly(
				LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31), LocalDate.of(2027, 4, 30));
	}

	@Test
	void zeroOrNegativeRecurrenceOccursOnce() {
		assertThat(dates(forecast(BANK, "5000", 6, bill("Once", TODAY.plusDays(3), 0, "m", "100"))))
				.containsExactly(TODAY.plusDays(3));
		assertThat(dates(forecast(BANK, "5000", 6, bill("Negative", TODAY.plusDays(3), -1, "m", "100"))))
				.containsExactly(TODAY.plusDays(3));
	}

	@Test
	void unknownRecurrenceTypeOccursOnce() {
		assertThat(dates(forecast(BANK, "5000", 6, bill("Odd", TODAY.plusDays(3), 1, "x", "100"))))
				.containsExactly(TODAY.plusDays(3));
	}

	@Test
	void scheduleDueAfterTheEndIsLeftOut() {
		assertThat(forecast(BANK, "5000", 3, bill("Later", TODAY.plusMonths(4), 1, "m", "100")).events()).isEmpty();
	}

	@Test
	void overduePaymentsAreCountedFromToday() {
		CashFlowForecast result = forecast(BANK, "5000", 1, bill("Late", TODAY.minusDays(20), 2, "w", "100"));

		assertThat(result.events()).extracting(ForecastEvent::date, ForecastEvent::overdue).containsExactly(
				org.assertj.core.groups.Tuple.tuple(TODAY, true),
				org.assertj.core.groups.Tuple.tuple(TODAY, true),
				org.assertj.core.groups.Tuple.tuple(LocalDate.of(2027, 1, 23), false),
				org.assertj.core.groups.Tuple.tuple(LocalDate.of(2027, 2, 6), false));
		assertThat(result.overdueCount()).isEqualTo(2);
		assertThat(result.endBalance()).isEqualTo(new Money("4600"));
	}

	@Test
	void longOverdueDailyScheduleIsCapped() {
		CashFlowForecast result = forecast(BANK, "1000000", 1, bill("Ancient", TODAY.minusYears(10), 1, "d", "1"));

		assertThat(result.events()).hasSize(CashFlowForecastService.MAX_OCCURRENCES_PER_SCHEDULE);
		assertThat(result.events()).allSatisfy(event -> assertThat(event.overdue()).isTrue());
	}

	@Test
	void onlyPostingsToTheChosenAccountCount() {
		ScheduledTransaction other = schedule("Card bill", TODAY.plusDays(1), 1, "m",
				new Journal("Card bill", "Liabilities:Credit Card:Visa", new Money("200")),
				new Journal("Card bill", OFFSET, new Money("-200")));

		assertThat(forecast(BANK, "5000", 1, other).events()).isEmpty();
		assertThat(forecast(OFFSET, "5000", 1, other).events()).extracting(ForecastEvent::amount)
				.containsOnly(new Money("-200"));
	}

	@Test
	void accountNamesMustMatchExactly() {
		ScheduledTransaction bill = schedule("Fee", TODAY.plusDays(1), 1, "m",
				new Journal("Fee", BANK + " Savings", new Money("-10")),
				new Journal("Fee", "Expenses:Bank Fees", new Money("10")));

		assertThat(forecast(BANK, "5000", 1, bill).events()).isEmpty();
	}

	@Test
	void transfersBetweenCashAccountsCancelOutForAllCashAccounts() {
		ScheduledTransaction transfer = schedule("Save", TODAY.plusDays(1), 1, "m",
				new Journal("Save", BANK, new Money("-300")),
				new Journal("Save", OFFSET, new Money("300")));

		assertThat(forecast(ALL, "5000", 3, transfer).events()).isEmpty();
		assertThat(forecast(BANK, "5000", 3, transfer).events()).extracting(ForecastEvent::amount)
				.containsOnly(new Money("-300"));
		assertThat(forecast(OFFSET, "5000", 3, transfer).events()).extracting(ForecastEvent::amount)
				.containsOnly(new Money("300"));
	}

	@Test
	void allCashAccountsAddsUpEveryCashPosting() {
		ScheduledTransaction split = schedule("Pay", TODAY.plusDays(1), 1, "y",
				new Journal("Pay", BANK, new Money("2000")),
				new Journal("Pay", OFFSET, new Money("500")),
				new Journal("Pay", "Income:Employment:Salary", new Money("-2500")));

		assertThat(forecast(ALL, "5000", 3, split).events()).extracting(ForecastEvent::amount)
				.containsExactly(new Money("2500"));
	}

	@Test
	void allCashAccountsIncludesBankAccounts() {
		ScheduledTransaction bills = schedule("Bills", TODAY.plusDays(1), 1, "y",
				new Journal("Bills", "Assets:Bank:My Bank Savings", new Money("-200")),
				new Journal("Bills", "assets:cash:wallet", new Money("-20")),
				new Journal("Bills", "Assets:Shares:VDHG", new Money("-80")),
				new Journal("Bills", "Expenses:Bills", new Money("300")));

		assertThat(forecast(ALL, "5000", 3, bills).events()).extracting(ForecastEvent::amount)
				.containsExactly(new Money("-220"));
	}

	@Test
	void journalsWithoutAnAmountOrAccountAreIgnored() {
		ScheduledTransaction partial = schedule("Partial", TODAY.plusDays(1), 1, "y",
				new Journal("Partial", "Expenses:Bills", new Money("50")),
				new Journal("Partial", BANK, null),
				new Journal("Partial", null, new Money("-50")));

		assertThat(forecast(BANK, "5000", 3, partial).events()).isEmpty();
	}

	@Test
	void sameDayPaymentsAreOrderedByDescription() {
		LocalDate day = TODAY.plusDays(2);
		CashFlowForecast result = forecast(BANK, "5000", 1,
				bill("Water", day, 1, "y", "50"), bill("Gas", day, 1, "y", "40"), pay("Bonus", day, 1, "y", "100"));

		assertThat(result.events()).extracting(ForecastEvent::description).containsExactly("Bonus", "Gas", "Water");
		assertThat(result.events()).extracting(ForecastEvent::balance)
				.containsExactly(new Money("5100"), new Money("5060"), new Money("5010"));
	}

	@Test
	void lowestBalanceAndItsDateAreTracked() {
		CashFlowForecast result = forecast(BANK, "3000", 2,
				bill("Insurance", TODAY.plusDays(10), 1, "y", "2500"),
				pay("Salary", TODAY.plusDays(20), 1, "m", "4000"));

		assertThat(result.lowestBalance()).isEqualTo(new Money("500"));
		assertThat(result.lowestDate()).isEqualTo(TODAY.plusDays(10));
	}

	@Test
	void warningRecordsWhenTheBalanceDipsAndRecovers() {
		CashFlowForecast result = forecast(BANK, "3000", 2,
				bill("Insurance", TODAY.plusDays(10), 1, "y", "2500"),
				pay("Salary", TODAY.plusDays(20), 1, "m", "4000"));

		assertThat(result.hasWarning()).isTrue();
		assertThat(result.firstBelowDate()).isEqualTo(TODAY.plusDays(10));
		assertThat(result.recoveredDate()).isEqualTo(TODAY.plusDays(20));
		assertThat(result.events()).extracting(ForecastEvent::belowThreshold).containsExactly(true, false, false);
	}

	@Test
	void warningWithoutRecovery() {
		CashFlowForecast result = forecast(BANK, "1500", 3, bill("Rent", TODAY.plusDays(1), 1, "m", "400"));

		assertThat(result.firstBelowDate()).isEqualTo(LocalDate.of(2027, 2, 16));
		assertThat(result.recoveredDate()).isNull();
	}

	@Test
	void startingBelowTheThresholdWarnsFromToday() {
		CashFlowForecast result = forecast(BANK, "500", 1, pay("Salary", TODAY.plusDays(3), 1, "y", "2000"));

		assertThat(result.firstBelowDate()).isEqualTo(TODAY);
		assertThat(result.recoveredDate()).isEqualTo(TODAY.plusDays(3));
	}

	@Test
	void balanceExactlyAtTheThresholdIsNotBelow() {
		CashFlowForecast result = forecast(BANK, "1500", 1, bill("Rent", TODAY.plusDays(1), 1, "y", "500"));

		assertThat(result.hasWarning()).isFalse();
		assertThat(result.events().getFirst().belowThreshold()).isFalse();
	}

	@Test
	void monthlySummarySplitsMoneyInAndOutAndCarriesTheBalance() {
		CashFlowForecast result = forecast(BANK, "3000", 2,
				pay("Salary", LocalDate.of(2027, 1, 20), 1, "y", "4000"),
				bill("Rent", LocalDate.of(2027, 1, 25), 1, "y", "1500"),
				bill("Car", LocalDate.of(2027, 3, 1), 1, "y", "6000"));

		ForecastMonth january = result.months().get(0);
		assertThat(january.incoming()).isEqualTo(new Money("4000"));
		assertThat(january.outgoing()).isEqualTo(new Money("1500"));
		assertThat(january.closingBalance()).isEqualTo(new Money("5500"));
		assertThat(january.belowThreshold()).isFalse();
		assertThat(january.events()).hasSize(2);

		ForecastMonth february = result.months().get(1);
		assertThat(february.events()).isEmpty();
		assertThat(february.incoming().isZero()).isTrue();
		assertThat(february.closingBalance()).isEqualTo(new Money("5500"));

		ForecastMonth march = result.months().get(2);
		assertThat(march.outgoing()).isEqualTo(new Money("6000"));
		assertThat(march.closingBalance()).isEqualTo(new Money("-500"));
		assertThat(march.belowThreshold()).isTrue();
	}

	@Test
	void monthStaysFlaggedWhenItDipsThenRecovers() {
		CashFlowForecast result = forecast(BANK, "2000", 1,
				bill("Insurance", LocalDate.of(2027, 1, 20), 1, "y", "1500"),
				pay("Salary", LocalDate.of(2027, 1, 28), 1, "y", "3000"));

		assertThat(result.months().getFirst().belowThreshold()).isTrue();
		assertThat(result.months().getFirst().closingBalance()).isEqualTo(new Money("3500"));
	}

	@Test
	void incomingFlagFollowsTheSign() {
		CashFlowForecast result = forecast(BANK, "5000", 1,
				pay("Salary", TODAY.plusDays(1), 1, "y", "100"), bill("Rent", TODAY.plusDays(2), 1, "y", "50"));

		assertThat(result.events()).extracting(ForecastEvent::isIncoming).containsExactly(true, false);
	}

	@Test
	void chartJsonStartsTodayAndHasOnePointPerPayment() {
		CashFlowForecastService service = new CashFlowForecastService(null, null, null);
		CashFlowForecast result = forecast(BANK, "5000", 1, bill("Rent", LocalDate.of(2027, 1, 20), 1, "y", "500"));

		assertThat(service.createChartJson(result)).isEqualTo(
				"[{\"label\":\"15 Jan 2027\",\"description\":\"Today\",\"balance\":5000},"
						+ "{\"label\":\"20 Jan 2027\",\"description\":\"Rent\",\"balance\":4500}]");
	}

	@Test
	void chartJsonEscapesDescriptions() {
		CashFlowForecastService service = new CashFlowForecastService(null, null, null);
		CashFlowForecast result = forecast(BANK, "5000", 1, bill("Tom \"&\" <Jerry>", TODAY.plusDays(1), 1, "y", "1"));

		assertThat(service.createChartJson(result)).contains("Tom \\\"&\\\" <Jerry>");
	}
}
