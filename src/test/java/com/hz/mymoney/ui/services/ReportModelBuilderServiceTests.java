package com.hz.mymoney.ui.services;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.ChartOfAccounts;
import com.hz.mymoney.data.models.coa.Movement;
import com.hz.mymoney.data.models.ledger.Posting;
import com.hz.mymoney.ui.models.Transaction;
import com.hz.mymoney.ui.models.templates.TaxYear;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.PriorityQueue;

import static com.hz.mymoney.configuration.AccountConstants.*;
import static org.junit.jupiter.api.Assertions.*;

class ReportModelBuilderServiceTests {

	private static final LocalDate FY_START = LocalDate.of(2025, 7, 1);
	private static final LocalDate FY_END = LocalDate.of(2026, 6, 30);
	private static final String SALARY = SALARY_INCOME;
	private static final String DIVIDENDS = INVESTMENT_INCOME + "Dividend";
	private static final String SUPER_FUND = SUPER_ACCOUNTS + ":Fund";

	private final ReportModelBuilderService service = new ReportModelBuilderService();
	private ChartOfAccounts coa;

	@BeforeEach
	void setUp() {
		coa = new ChartOfAccounts(FY_END);
	}

	private void post(String account, String amount, LocalDate date) {
		post(account, amount, date, null);
	}

	private void post(String account, String amount, LocalDate date, String note) {
		coa.addPosting(new Posting(account, new Money(amount), note), date, "desc " + account, "Assets:Bank", Money.ZERO);
	}

	private TaxYear taxYear() {
		return service.createTaxYear(FY_START, coa);
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, new Money(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
	}

	// --- empty chart ---

	@Test
	void emptyChartGivesZeroTotals() {
		TaxYear year = taxYear();

		assertMoney("0", year.getEarnedIncome());
		assertMoney("0", year.getInvestmentIncomeAmount());
		assertMoney("0", year.getTaxDeductionsAmount());
		assertMoney("0", year.getDonationsAmount());
		assertMoney("0", year.getSalaryTaxPaidAmount());
		assertMoney("0", year.getPAYGPaidAmount());
		assertMoney("0", year.getImputationCreditAmount());
		assertMoney("0", year.getSuperContribAmount());
		assertTrue(year.getImputationTransactions().isEmpty());
	}

	// --- income ---

	@Test
	void incomeIncludesBothEndsOfTheFinancialYear() {
		post(SALARY, "-1", FY_START.minusDays(1));
		post(SALARY, "-10", FY_START);
		post(SALARY, "-100", FY_END);
		post(SALARY, "-1000", FY_END.plusDays(1));

		assertMoney("110", taxYear().getEarnedIncome());
	}

	@Test
	void incomeAccountWithNoMovementInTheYearIsIgnored() {
		post(SALARY, "-500", FY_START.minusYears(1));

		assertMoney("0", taxYear().getEarnedIncome());
	}

	@Test
	void incomeAccountWithZeroTotalIsIgnored() {
		post(SALARY, "-100", FY_START.plusDays(10));
		post(SALARY, "100", FY_START.plusDays(20));

		assertMoney("0", taxYear().getEarnedIncome());
	}

	@Test
	void incomeAccountWhoseAllTimeTotalIsZeroIsIgnoredEvenWithIncomeInTheYear() {
		post(SALARY, "500", FY_START.minusYears(1));
		post(SALARY, "-500", FY_START.plusDays(10));

		assertMoney("0", taxYear().getEarnedIncome());
	}

	@Test
	void investmentAndInterestIncomeAreReported() {
		post(DIVIDENDS, "-10", FY_START.plusDays(5));
		post(INTEREST_INCOME, "-1", FY_START.plusDays(6));

		assertMoney("11", taxYear().getInvestmentIncomeAmount());
	}

	@Test
	void incomeAccountsMatchRegardlessOfCase() {
		post("income:employment:salary", "-100", FY_START.plusDays(5));

		assertMoney("100", taxYear().getEarnedIncome());
	}

	// --- expenses ---

	@Test
	void expensesAreSplitIntoDeductionsDonationsAndSalaryTax() {
		post(TAX_DEDUCTIONS + "Work", "1", FY_START.plusDays(1));
		post(DONATIONS, "10", FY_START.plusDays(2));
		post(EMPLOYMENT_TAXES, "100", FY_START.plusDays(3));

		TaxYear year = taxYear();
		assertMoney("1", year.getTaxDeductionsAmount());
		assertMoney("10", year.getDonationsAmount());
		assertMoney("100", year.getSalaryTaxPaidAmount());
	}

	@Test
	void expensesOutsideTheYearAreExcluded() {
		post(DONATIONS, "1", FY_START.minusDays(1));
		post(DONATIONS, "10", FY_START);
		post(DONATIONS, "100", FY_END);
		post(DONATIONS, "1000", FY_END.plusDays(1));

		assertMoney("110", taxYear().getDonationsAmount());
	}

	@Test
	void expenseAccountWithZeroTotalIsIgnored() {
		post(DONATIONS, "50", FY_START.plusDays(1));
		post(DONATIONS, "-50", FY_START.plusDays(2));

		assertMoney("0", taxYear().getDonationsAmount());
	}

	// --- imputation credits ---

	@Test
	void imputationKeepsOnlyNonNegativeAmountsInTheYear() {
		post(IMPUTATION_ACCOUNT, "1", FY_START.minusDays(1));
		post(IMPUTATION_ACCOUNT, "10", FY_START);
		post(IMPUTATION_ACCOUNT, "-100", FY_START.plusDays(1));
		post(IMPUTATION_ACCOUNT, "0", FY_START.plusDays(2));
		post(IMPUTATION_ACCOUNT, "1000", FY_END);

		TaxYear year = taxYear();
		assertEquals(3, year.getImputationTransactions().size());
		assertMoney("1010", year.getImputationCreditAmount());
	}

	@Test
	void imputationIsIncludedEvenWhenTheAccountTotalIsZero() {
		post(IMPUTATION_ACCOUNT, "30", FY_START.plusDays(1));
		post(IMPUTATION_ACCOUNT, "-30", FY_START.plusDays(2));

		assertMoney("30", taxYear().getImputationCreditAmount());
	}

	@Test
	void imputationCreditsAddToInvestmentIncome() {
		post(DIVIDENDS, "-70", FY_START.plusDays(1));
		post(IMPUTATION_ACCOUNT, "30", FY_START.plusDays(1));

		assertMoney("100", taxYear().getInvestmentIncomeAmount());
	}

	@Test
	void imputationTransactionsAreSortedByDateAndCarryTheirDetails() {
		post(IMPUTATION_ACCOUNT, "2", FY_START.plusDays(20), "second");
		post(IMPUTATION_ACCOUNT, "1", FY_START.plusDays(10));

		List<Transaction> transactions = taxYear().getImputationTransactions();

		assertEquals(FY_START.plusDays(10), transactions.get(0).asAt());
		assertEquals("desc " + IMPUTATION_ACCOUNT, transactions.get(0).description());
		assertEquals(FY_START.plusDays(20), transactions.get(1).asAt());
		assertEquals("second", transactions.get(1).description());
		Transaction first = transactions.get(0);
		assertEquals(IMPUTATION_ACCOUNT, first.destinationAccount());
		assertEquals("Assets:Bank", first.sourceAccount());
		assertFalse(first.isShares());
		assertMoney("1", first.amount());
	}

	// --- super contributions ---

	@Test
	void superContributionsNeedTheContributionNoteAndAPositiveAmount() {
		post(SUPER_FUND, "1", FY_START.plusDays(1), SUPER_CONTRIBUTION_NOTE);
		post(SUPER_FUND, "10", FY_START.plusDays(2), SUPER_CONTRIBUTION_NOTE.toLowerCase());
		post(SUPER_FUND, "100", FY_START.plusDays(3), "Employer payment");
		post(SUPER_FUND, "-1000", FY_START.plusDays(4), SUPER_CONTRIBUTION_NOTE);
		post(SUPER_FUND, "10000", FY_START.plusDays(5));

		assertMoney("11", taxYear().getSuperContribAmount());
	}

	@Test
	void superContributionsOutsideTheYearAreExcluded() {
		post(SUPER_FUND, "1", FY_START.minusDays(1), SUPER_CONTRIBUTION_NOTE);
		post(SUPER_FUND, "10", FY_END, SUPER_CONTRIBUTION_NOTE);
		post(SUPER_FUND, "100", FY_END.plusDays(1), SUPER_CONTRIBUTION_NOTE);

		assertMoney("10", taxYear().getSuperContribAmount());
	}

	@Test
	void superContributionsAreTakenOffEarnedIncome() {
		post(SALARY, "-1000", FY_START.plusDays(1));
		post(SUPER_FUND, "100", FY_START.plusDays(1), SUPER_CONTRIBUTION_NOTE);

		assertMoney("900", taxYear().getEarnedIncome());
	}

	// --- PAYG ---

	@Test
	void paygWindowIsShiftedThreeMonthsLater() {
		LocalDate paygStart = FY_START.plusMonths(3);
		LocalDate paygEnd = FY_END.plusMonths(3);

		post(PAYG_DEDUCTIONS, "1", paygStart.minusDays(1));
		post(PAYG_DEDUCTIONS, "10", paygStart);
		post(PAYG_DEDUCTIONS, "100", paygEnd);
		post(PAYG_DEDUCTIONS, "1000", paygEnd.plusDays(1));

		assertMoney("110", taxYear().getPAYGPaidAmount());
	}

	@Test
	void paygPaidInTheFirstThreeMonthsOfTheYearBelongsToThePreviousYear() {
		post(PAYG_DEDUCTIONS, "500", FY_START.plusDays(10));

		assertMoney("0", taxYear().getPAYGPaidAmount());
	}

	@Test
	void paygDropsNegativeAmounts() {
		post(PAYG_DEDUCTIONS, "100", FY_START.plusMonths(4));
		post(PAYG_DEDUCTIONS, "-40", FY_START.plusMonths(5));

		assertMoney("100", taxYear().getPAYGPaidAmount());
	}

	@Test
	void paygIgnoresAccountsThatOnlyStartWithThePaygName() {
		post(PAYG_DEDUCTIONS + "i", "25", FY_START.plusMonths(4));

		assertMoney("0", taxYear().getPAYGPaidAmount());
	}

	@Test
	void paygIgnoresSubAccountsOfThePaygAccount() {
		post(PAYG_DEDUCTIONS + ":Other", "25", FY_START.plusMonths(4));

		assertMoney("0", taxYear().getPAYGPaidAmount());
	}

	@Test
	void paygNameMatchIsCaseInSensitive() {
		post(PAYG_DEDUCTIONS.toLowerCase(), "25", FY_START.plusMonths(4));

		assertMoney("25", taxYear().getPAYGPaidAmount());
	}

	@Test
	void paygCountsOnlyTheExactAccountWhenSimilarAccountsExist() {
		post(PAYG_DEDUCTIONS, "100", FY_START.plusMonths(4));
		post(PAYG_DEDUCTIONS + "i", "25", FY_START.plusMonths(4));

		assertMoney("100", taxYear().getPAYGPaidAmount());
	}

	// --- mapMovementsToTransactions ---

	private static Movement movement(LocalDate date, String amount, String price) {
		return new Movement(date, "Assets:Bank", "Buy", new Money(amount), new Money(price), "ABC", false, Money.ZERO, null);
	}

	@Test
	void mapMovementsUsesValueForNonShareAccounts() {
		PriorityQueue<Movement> movements = new PriorityQueue<>(List.of(movement(FY_START, "4", "2.5")));

		Transaction transaction = service.mapMovementsToTransactions(movements, "Assets:Cash", false).get(0);

		assertMoney("10", transaction.amount());
		assertFalse(transaction.isShares());
		assertMoney("2.5", transaction.sharePrice());
		assertEquals("Assets:Cash", transaction.destinationAccount());
	}

	@Test
	void mapMovementsUsesShareCountForShareAccounts() {
		PriorityQueue<Movement> movements = new PriorityQueue<>(List.of(movement(FY_START, "4", "2.5")));

		Transaction transaction = service.mapMovementsToTransactions(movements, SHARE_ACCOUNTS + "ABC", true).get(0);

		assertMoney("4", transaction.amount());
		assertTrue(transaction.isShares());
	}

	@Test
	void mapMovementsSortsByDate() {
		PriorityQueue<Movement> movements = new PriorityQueue<>(List.of(
				movement(FY_START.plusDays(3), "3", "1"),
				movement(FY_START.plusDays(1), "1", "1"),
				movement(FY_START.plusDays(2), "2", "1")));

		List<LocalDate> dates = service.mapMovementsToTransactions(movements, "Assets:Cash", false).stream()
				.map(Transaction::asAt)
				.toList();

		assertEquals(List.of(FY_START.plusDays(1), FY_START.plusDays(2), FY_START.plusDays(3)), dates);
	}

	@Test
	void mapMovementsOfAnEmptyQueueIsEmpty() {
		assertTrue(service.mapMovementsToTransactions(new PriorityQueue<>(), "Assets:Cash", false).isEmpty());
	}
}
