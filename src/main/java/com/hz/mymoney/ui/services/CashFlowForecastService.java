package com.hz.mymoney.ui.services;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.AccountName;
import com.hz.mymoney.data.models.coa.ChartOfAccounts;
import com.hz.mymoney.data.services.LedgerServices;
import com.hz.mymoney.data.services.PriceHistoryServices;
import com.hz.mymoney.ui.models.CashFlowForecast;
import com.hz.mymoney.ui.models.ForecastEvent;
import com.hz.mymoney.ui.models.ForecastMonth;
import com.hz.mymoney.ui.models.Journal;
import com.hz.mymoney.ui.models.ScheduledTransaction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static com.hz.mymoney.configuration.AccountConstants.ASSETS_PREFIX;
import static com.hz.mymoney.configuration.AccountConstants.CASH_ACCOUNTS;

/**
 * Projects a cash balance forward by replaying every scheduled payment that touches the account.
 * Overdue schedules have not been posted yet, so they are counted from today.
 */
@Service
@RequiredArgsConstructor
public class CashFlowForecastService {
	// Bank accounts hold the money most schedules move, so they count as cash here
	public static final String ALL_CASH_ACCOUNTS = CASH_ACCOUNTS + "," + ASSETS_PREFIX + "Bank:";
	public static final List<Integer> PERIODS = List.of(3, 6, 12);
	public static final int DEFAULT_PERIOD = 6;

	// Stops a long-overdue daily schedule from producing an unbounded list
	static final int MAX_OCCURRENCES_PER_SCHEDULE = 1000;

	private static final DateTimeFormatter CHART_LABEL = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

	private final LedgerServices ledgerServices;
	private final PriceHistoryServices priceHistoryServices;
	private final ModelBuilderService modelBuilderService;

	public List<String> getCashAccounts() {
		return ledgerServices.getCoa().getAccountsOfType(ALL_CASH_ACCOUNTS, true).stream()
				.map(com.hz.mymoney.data.models.coa.Account::getName)
				.map(AccountName::value)
				.toList();
	}

	public CashFlowForecast createForecast(String account, int months, Money threshold) {
		ChartOfAccounts coa = ledgerServices.getCoa();
		var investmentHistory = priceHistoryServices.getInvestmentHistory();
		Money startBalance = isAccountGroup(account)
				? coa.getBalanceForAccountType(account, investmentHistory)
				: coa.getBalanceForAccount(account, investmentHistory);
		return calculate(account, startBalance, modelBuilderService.getScheduledTransactions(), LocalDate.now(), months, threshold);
	}

	public String createChartJson(CashFlowForecast forecast) {
		List<ChartPoint> points = new ArrayList<>();
		points.add(new ChartPoint(forecast.startDate().format(CHART_LABEL), "Today", forecast.startBalance().amount()));
		forecast.events().forEach(event ->
				points.add(new ChartPoint(event.date().format(CHART_LABEL), event.description(), event.balance().amount())));
		return JsonMapper.builder().build().writeValueAsString(points);
	}

	record ChartPoint(String label, String description, BigDecimal balance) {
	}

	static CashFlowForecast calculate(String account, Money startBalance, List<ScheduledTransaction> schedules,
									  LocalDate today, int months, Money threshold) {
		LocalDate endDate = today.plusMonths(months);

		List<Occurrence> occurrences = new ArrayList<>();
		for (ScheduledTransaction schedule : schedules) {
			Money net = netMovement(schedule, account);
			if (net.isZero()) {
				continue;
			}
			for (int n = 0; n < MAX_OCCURRENCES_PER_SCHEDULE; n++) {
				LocalDate date = occurrence(schedule, n);
				if (date == null || date.isAfter(endDate)) {
					break;
				}
				boolean overdue = date.isBefore(today);
				occurrences.add(new Occurrence(overdue ? today : date, schedule.description(), net, overdue));
				if (schedule.recurrenceAmount() <= 0) {
					break;
				}
			}
		}
		occurrences.sort(Comparator.comparing(Occurrence::date).thenComparing(Occurrence::description));

		Money balance = startBalance;
		Money lowest = startBalance;
		LocalDate lowestDate = today;
		LocalDate firstBelow = isBelow(startBalance, threshold) ? today : null;
		LocalDate recovered = null;
		List<ForecastEvent> events = new ArrayList<>();

		for (Occurrence occurrence : occurrences) {
			balance = balance.add(occurrence.amount());
			boolean below = isBelow(balance, threshold);
			events.add(new ForecastEvent(occurrence.date(), occurrence.description(), occurrence.amount(), balance, occurrence.overdue(), below));
			if (balance.compareTo(lowest) < 0) {
				lowest = balance;
				lowestDate = occurrence.date();
			}
			if (below && firstBelow == null) {
				firstBelow = occurrence.date();
			} else if (!below && firstBelow != null && recovered == null) {
				recovered = occurrence.date();
			}
		}

		return new CashFlowForecast(account, today, endDate, threshold, startBalance, lowest, lowestDate, balance,
				firstBelow, recovered, List.copyOf(events), summariseByMonth(events, startBalance, today, endDate, threshold));
	}

	private static List<ForecastMonth> summariseByMonth(List<ForecastEvent> events, Money startBalance,
														LocalDate today, LocalDate endDate, Money threshold) {
		List<ForecastMonth> months = new ArrayList<>();
		Money closing = startBalance;
		for (YearMonth month = YearMonth.from(today); !month.isAfter(YearMonth.from(endDate)); month = month.plusMonths(1)) {
			YearMonth current = month;
			List<ForecastEvent> monthEvents = events.stream()
					.filter(event -> YearMonth.from(event.date()).equals(current))
					.toList();
			Money incoming = Money.ZERO;
			Money outgoing = Money.ZERO;
			boolean below = isBelow(closing, threshold);
			for (ForecastEvent event : monthEvents) {
				if (event.amount().isPositive()) {
					incoming = incoming.add(event.amount());
				} else {
					outgoing = outgoing.add(event.amount().abs());
				}
				closing = event.balance();
				below |= event.belowThreshold();
			}
			months.add(new ForecastMonth(month, incoming, outgoing, closing, below, monthEvents));
		}
		return List.copyOf(months);
	}

	private static Money netMovement(ScheduledTransaction schedule, String account) {
		return schedule.journals().stream()
				.filter(journal -> journal.amount() != null && journal.destinationAccount() != null)
				.filter(journal -> matchesAccount(journal, account))
				.map(Journal::amount)
				.reduce(Money.ZERO, Money::add);
	}

	private static boolean matchesAccount(Journal journal, String account) {
		return isAccountGroup(account)
				? java.util.Arrays.stream(account.split(","))
						.anyMatch(prefix -> journal.destinationAccount().toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT)))
				: journal.destinationAccount().equals(account);
	}

	private static boolean isAccountGroup(String account) {
		return account.endsWith(":");
	}

	private static boolean isBelow(Money balance, Money threshold) {
		return balance.compareTo(threshold) < 0;
	}

	// Each step is counted from the original due date so month-end dates don't drift (31 Jan, 28 Feb, 31 Mar)
	private static LocalDate occurrence(ScheduledTransaction schedule, int n) {
		if (n == 0) {
			return schedule.dueDate();
		}
		long step = (long) n * schedule.recurrenceAmount();
		return switch (schedule.recurrenceType().toLowerCase(Locale.ROOT)) {
			case "d" -> schedule.dueDate().plusDays(step);
			case "w" -> schedule.dueDate().plusWeeks(step);
			case "m" -> schedule.dueDate().plusMonths(step);
			case "y" -> schedule.dueDate().plusYears(step);
			default -> null;
		};
	}

	private record Occurrence(LocalDate date, String description, Money amount, boolean overdue) {
	}
}
