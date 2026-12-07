package com.hz.mymoney;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.ChartOfAccounts;
import com.hz.mymoney.data.models.coa.InvestmentHistory;
import com.hz.mymoney.data.models.coa.InvestmentHistoryEntry;
import com.hz.mymoney.data.models.coa.Schedule;
import com.hz.mymoney.data.models.ledger.Ledger;
import com.hz.mymoney.data.services.LedgerServices;
import com.hz.mymoney.data.services.PriceHistoryServices;
import com.hz.mymoney.data.services.SchedulesServices;
import com.hz.mymoney.ui.models.Account;
import com.hz.mymoney.ui.models.HealthIndicator;
import com.hz.mymoney.ui.models.IncomeExpense;
import com.hz.mymoney.ui.models.InvestmentSummary;
import com.hz.mymoney.ui.models.MixData;
import com.hz.mymoney.ui.models.MixPart;
import com.hz.mymoney.ui.models.MonthlyIncomeExpense;
import com.hz.mymoney.ui.models.NetAssetLiabilityPosition;
import com.hz.mymoney.ui.models.ScheduledTransaction;
import com.hz.mymoney.ui.models.SummedTransaction;
import com.hz.mymoney.ui.models.Transaction;
import com.hz.mymoney.ui.models.templates.AllAccountsTemplateData;
import com.hz.mymoney.ui.models.templates.EquityTemplateData;
import com.hz.mymoney.ui.models.templates.InvestmentsTemplateData;
import com.hz.mymoney.ui.models.templates.NetWorthTemplateData;
import com.hz.mymoney.ui.models.templates.SingleAccountTemplateData;
import com.hz.mymoney.ui.models.templates.SuperTemplateData;
import com.hz.mymoney.ui.models.templates.TaxTemplateData;
import com.hz.mymoney.ui.models.templates.TrendsTemplateData;
import com.hz.mymoney.ui.services.ModelBuilderService;
import com.hz.mymoney.ui.services.ReportModelBuilderService;
import com.hz.mymoney.utilities.LedgerHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ModelBuilderServiceTests {

	private static final DateTimeFormatter LEDGER_DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");
	private static final LocalDate TODAY = LocalDate.now();

	private LedgerServices ledgerServices;
	private SchedulesServices schedulesServices;
	private ReportModelBuilderService reportModelBuilderService;
	private ModelBuilderService service;

	private static String daysAgo(int days) {
		return TODAY.minusDays(days).format(LEDGER_DATE);
	}

	// Dates are relative to today because the service measures periods from LocalDate.now()
	private static String ledgerText() {
		return daysAgo(60) + " Checking Opening balance\n"
				+ "  Assets:Cash:Checking  $20,000.00\n"
				+ "  Equity:Opening Balances:Cash  -$20,000.00\n"
				+ daysAgo(60) + " Property Opening Balance\n"
				+ "  Assets:Property:House  $500,000.00\n"
				+ "  Equity:Property:Purchased:House  -$500,000.00\n"
				+ daysAgo(60) + " Mortgage Opening balance\n"
				+ "  Equity:Property:Mortgage:House  $300,000.00\n"
				+ "  Liabilities:Mortgage:Home Loan  -$300,000.00\n"
				+ daysAgo(60) + " Super Opening balance\n"
				+ "  Assets:Superannuation:My Super  $5,000.00\n"
				+ "  Equity:Opening Balances:Superannuation  -$5,000.00\n"
				+ daysAgo(30) + " Grocery Store\n"
				+ "  Expenses:Food:Groceries  $50.00\n"
				+ "  Liabilities:Credit Card:Visa  -$50.00\n"
				+ daysAgo(20) + " Salary\n"
				+ "  Income:Employment:Salary  -$1,000.00\n"
				+ "  Assets:Cash:Checking  $1,000.00\n"
				+ daysAgo(10) + " ETF purchase\n"
				+ "  Assets:Shares:VDHG  10  VDHG @ $75.50\n"
				+ "  Assets:Cash:Checking  -$755.00\n";
	}

	@BeforeEach
	void setUp() {
		Ledger ledger = LedgerHelper.parseStringToLedger(ledgerText());
		LedgerServices builder = new LedgerServices(null);
		builder.makeChartOfAccounts(ledger);
		ChartOfAccounts coa = builder.getCoa();

		SortedSet<InvestmentHistoryEntry> vdhgPrices = new TreeSet<>();
		vdhgPrices.add(new InvestmentHistoryEntry(TODAY.minusDays(6), Money.valueOf(78)));
		vdhgPrices.add(new InvestmentHistoryEntry(TODAY.minusDays(5), Money.valueOf(80)));
		InvestmentHistory history = new InvestmentHistory(Map.of("VDHG", vdhgPrices));

		ledgerServices = mock(LedgerServices.class);
		when(ledgerServices.getCoa()).thenReturn(coa);
		when(ledgerServices.getLedger()).thenReturn(ledger);

		PriceHistoryServices priceHistoryServices = mock(PriceHistoryServices.class);
		when(priceHistoryServices.getInvestmentHistory()).thenReturn(history);
		when(priceHistoryServices.getInvestmentValue(anyString(), any()))
				.thenAnswer(inv -> history.getInvestmentValue(inv.getArgument(0), inv.getArgument(1)));
		when(priceHistoryServices.getPreviousInvestmentValue(anyString(), any()))
				.thenAnswer(inv -> history.getPreviousInvestmentValue(inv.getArgument(0), inv.getArgument(1)));

		schedulesServices = mock(SchedulesServices.class);
		when(schedulesServices.getScheduledTransactions()).thenReturn(List.of());

		reportModelBuilderService = mock(ReportModelBuilderService.class);

		service = new ModelBuilderService(ledgerServices, priceHistoryServices, schedulesServices, reportModelBuilderService);
	}

	private static void assertMoney(int expected, Money actual) {
		assertEquals(0, Money.valueOf(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
	}

	private static void assertBetween(BigDecimal actual, String low, String high) {
		assertTrue(actual.compareTo(new BigDecimal(low)) >= 0 && actual.compareTo(new BigDecimal(high)) <= 0,
				() -> actual + " not in [" + low + ", " + high + "]");
	}

	private static Schedule schedule(String recurrence, String text) {
		return new Schedule(recurrence, LedgerHelper.parseStringToSingleLedgerEntry(text));
	}

	private static String today() {
		return TODAY.format(LEDGER_DATE);
	}

	@Test
	void isLedgerReadOnlyReflectsLedger() {
		assertEquals(ledgerServices.getLedger().isReadOnly(), service.isLedgerReadOnly());
	}

	@Test
	void createsFourHealthIndicators() {
		List<HealthIndicator> indicators = service.createHealthIndicators();

		assertEquals(List.of("Assets to Liabilities", "Liquidity", "Home Equity", "Unsecured Debt"),
				indicators.stream().map(HealthIndicator::title).toList());
		// 20,245 cash against a 10,000 minimum is above 1, and HealthIndicator caps ratios at 1
		assertEquals(0, BigDecimal.ONE.compareTo(indicators.get(1).ratio()));
		assertBetween(indicators.get(0).ratio(), "0.6", "0.7");
		assertBetween(indicators.get(2).ratio(), "0.6", "0.7");
	}

	@Test
	void assetMixTotalsAllAssetsAndSortsPartsAscending() {
		MixData mix = service.createAssetMixData();

		assertEquals("Asset mix", mix.title());
		assertMoney(526_045, mix.total());
		assertFalse(mix.parts().isEmpty());
		assertTrue(mix.parts().size() <= 5);
		List<Money> amounts = mix.parts().stream().map(MixPart::amount).toList();
		for (int i = 1; i < amounts.size(); i++) {
			assertTrue(amounts.get(i - 1).compareTo(amounts.get(i)) <= 0);
		}
	}

	@Test
	void liabilityMixUsesPositiveAmounts() {
		MixData mix = service.createLiabilityMixData();

		assertEquals("Liability mix", mix.title());
		assertMoney(300_050, mix.total());
		assertEquals(2, mix.parts().size());
		mix.parts().forEach(part -> assertTrue(part.amount().compareTo(Money.ZERO) > 0));
	}

	@Test
	void incomeExpenseUsesLastTwelveMonthsAndNoSchedules() {
		IncomeExpense result = service.createIncomeExpense();

		assertMoney(1000, result.actualIncome());
		assertMoney(50, result.actualExpense());
		assertMoney(0, result.projectedIncome());
		assertMoney(0, result.projectedExpense());
	}

	@Test
	void incomeExpenseProjectsScheduledTransactions() {
		when(schedulesServices.getScheduledTransactions()).thenReturn(List.of(
				schedule("1m", today() + " Pay\n  Income:Employment:Salary  -$100.00\n  Assets:Cash:Checking  $100.00\n"),
				schedule("1m", today() + " Rent\n  Expenses:Housing:Rent  $40.00\n  Assets:Cash:Checking  -$40.00\n")));

		IncomeExpense result = service.createIncomeExpense();

		assertTrue(result.projectedIncome().compareTo(Money.ZERO) > 0);
		assertTrue(result.projectedExpense().compareTo(Money.ZERO) > 0);
		assertTrue(result.projectedIncome().compareTo(result.projectedExpense()) > 0);
	}

	@Test
	void scheduledTransactionsMapPostingsToJournals() {
		when(schedulesServices.getScheduledTransactions()).thenReturn(List.of(
				schedule("2w", today() + " Pay\n  Income:Employment:Salary  -$100.00\n  Assets:Cash:Checking  $100.00  ;Paid in\n")));

		List<ScheduledTransaction> scheduled = service.getScheduledTransactions();

		assertEquals(1, scheduled.size());
		ScheduledTransaction pay = scheduled.getFirst();
		assertEquals("Pay", pay.description());
		assertTrue(pay.isIncoming());
		assertFalse(pay.isOutgoing());
		assertEquals(TODAY, pay.dueDate());
		assertMoney(100, pay.amount());
		assertEquals(2, pay.recurrenceAmount());
		assertEquals("w", pay.recurrenceType());
		assertEquals(2, pay.journals().size());
	}

	@Test
	void trendsForExactAccountPrefixAndEmptyName() {
		TrendsTemplateData exact = service.createTrendsTemplateData("Expenses:Food:Groceries", "1y");
		assertEquals("Expenses:Food:Groceries", exact.getAccount());
		assertMoney(50, exact.total().abs());

		TrendsTemplateData prefix = service.createTrendsTemplateData("Expenses:", "1y");
		assertMoney(50, prefix.total().abs());

		TrendsTemplateData empty = service.createTrendsTemplateData("", "1y");
		assertMoney(0, empty.total());
	}

	@Test
	void currentPositionListsAssetsAndLiabilitiesWithNotes() {
		NetAssetLiabilityPosition position = service.createCurrentPosition();

		assertEquals(4, position.assetAccounts.size());
		assertEquals(2, position.liabilityAccounts.size());
		Account checking = position.assetAccounts.stream()
				.filter(a -> a.fullName().equals("Assets:Cash:Checking")).findFirst().orElseThrow();
		assertMoney(20_245, checking.balance());
		assertTrue(checking.note().startsWith("Last Txn on " + TODAY.minusDays(10)), checking.note());

		Account shares = position.assetAccounts.stream().filter(Account::isShares).findFirst().orElseThrow();
		assertMoney(800, shares.balance());
		assertEquals("", shares.note());
	}

	@Test
	void searchAccountsMatchesByPrefix() {
		assertEquals(List.of("Assets:Cash:Checking"), service.searchAccounts("Assets:Cash"));
		assertTrue(service.searchAccounts("Nope").isEmpty());
	}

	@Test
	void monthlyIncomeExpenseSumsAndGroupsTransactions() {
		MonthlyIncomeExpense result = service.createMonthlyIncomeExpense(TODAY.minusDays(90), TODAY);

		assertMoney(1000, result.incoming());
		assertMoney(-50, result.outgoing());
		assertEquals(List.of("Salary", "Grocery Store"),
				result.transactions().stream().map(SummedTransaction::description).toList());
	}

	@Test
	void monthlyIncomeExpenseForSingleMonthUsesMonthEnd() {
		LocalDate monthStart = TODAY.minusDays(20).withDayOfMonth(1);

		MonthlyIncomeExpense result = service.createMonthlyIncomeExpense(monthStart);

		assertEquals(monthStart, result.asAt());
		assertMoney(1000, result.incoming());
	}

	@Test
	void netWorthCoversCurrentPosition() {
		NetWorthTemplateData netWorth = service.createNetWorthTemplateData();

		assertMoney(526_045, netWorth.getCurrentAssetBalance());
	}

	@Test
	void investmentTransactionsForShareCode() {
		List<Transaction> transactions = service.getInvestmentTransactionsFor("VDHG");

		assertFalse(transactions.isEmpty());
		for (int i = 1; i < transactions.size(); i++) {
			assertFalse(transactions.get(i).asAt().isBefore(transactions.get(i - 1).asAt()));
		}
		assertTrue(service.getInvestmentTransactionsFor("NONE").isEmpty());
	}

	@Test
	void currentInvestmentsSummariseShareHoldings() {
		InvestmentsTemplateData data = service.createCurrentInvestmentsTemplateData();

		assertEquals(1, data.investmentSummaries.size());
		InvestmentSummary vdhg = data.investmentSummaries.getFirst();
		assertEquals("VDHG", vdhg.code());
		assertMoney(80, vdhg.lastPrice());
		assertMoney(78, vdhg.priorPrice());
		assertMoney(800, vdhg.balance());
	}

	@Test
	void priorInvestmentsAreEmptyWithoutClosedHoldings() {
		assertTrue(service.createPriorInvestmentsTemplateData().investmentSummaries.isEmpty());
	}

	@Test
	void accountsTemplateDataSplitsByType() {
		AllAccountsTemplateData data = service.createAccountsTemplateData(TODAY.minusDays(90), TODAY);

		assertEquals(4, data.assetAccounts.size());
		assertEquals(2, data.liabilityAccounts.size());
		assertEquals(List.of("Income:Employment:Salary"), data.incomeAccounts.stream().map(Account::fullName).toList());
		assertEquals(List.of("Expenses:Food:Groceries"), data.expenseAccounts.stream().map(Account::fullName).toList());
		assertMoney(1000, data.incomeAccounts.getFirst().balance());
	}

	@Test
	void accountsTemplateDataDefaultsToCurrentFinancialYear() {
		AllAccountsTemplateData data = service.createAccountsTemplateData();

		LocalDate julyFirst = TODAY.withMonth(7).withDayOfMonth(1);
		LocalDate expectedStart = julyFirst.isAfter(TODAY) ? julyFirst.minusYears(1) : julyFirst;
		assertEquals(expectedStart, data.financialYear);
		assertFalse(data.assetAccounts.isEmpty());
	}

	@Test
	void singleAccountDataForAssetIncludesAllTransactions() {
		SingleAccountTemplateData data = service.createSingleAccountData("Assets:Cash:Checking", null);

		assertTrue(data.allTransactions);
		assertEquals(3, data.fyTransactions.size());
		assertMoney(20_245, data.account.balance());
	}

	@Test
	void singleAccountDataForExpenseUsesFinancialYear() {
		LocalDate start = TODAY.minusDays(90);

		SingleAccountTemplateData data = service.createSingleAccountData("Expenses:Food:Groceries", start);

		assertFalse(data.allTransactions);
		assertEquals(start, data.financialYear);
		assertEquals(1, data.fyTransactions.size());
	}

	@Test
	void singleAccountDataRejectsUnknownAccount() {
		assertThrows(IllegalArgumentException.class, () -> service.createSingleAccountData("Assets:Missing", null));
	}

	@Test
	void taxTemplateDataBuildsCurrentAndPriorYear() {
		TaxTemplateData data = service.createTaxTemplateData();

		assertNotNull(data);
		verify(reportModelBuilderService, times(2)).createTaxYear(any(), any());
	}

	@Test
	void incomeExpenseHistoryCoversTenYearsOldestFirst() {
		String json = service.createIncomeExpenseHistory(LocalDate.of(2025, 7, 1));

		JsonNode history = JsonMapper.builder().build().readTree(json);
		assertTrue(history.isArray());
		assertEquals(10, history.size());
		assertTrue(json.indexOf("FY16/17") < json.indexOf("FY25/26"), json);
		assertNotNull(service.createIncomeExpenseHistory());
	}

	@Test
	void equityTemplateDataListsEquityAccounts() {
		EquityTemplateData data = service.createEquityTemplateData();

		assertFalse(data.equityAccounts.isEmpty());
		assertTrue(data.equityAccounts.stream().allMatch(a -> a.fullName().startsWith("Equity")));
	}

	@Test
	void superTemplateDataListsSuperAccounts() {
		SuperTemplateData data = service.createSuperTemplateData();

		assertEquals(1, data.superAccounts.size());
	}

	@Test
	void getScheduleDelegatesToSchedulesService() {
		Schedule pay = schedule("1m", today() + " Pay\n  Income:Employment:Salary  -$100.00\n  Assets:Cash:Checking  $100.00\n");
		when(schedulesServices.findSchedule("Pay")).thenReturn(Optional.of(pay));

		assertSame(pay, service.getSchedule("Pay").orElseThrow());
	}
}
