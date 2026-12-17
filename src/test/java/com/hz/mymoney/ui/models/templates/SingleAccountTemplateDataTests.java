package com.hz.mymoney.ui.models.templates;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.Account;
import com.hz.mymoney.ui.models.Transaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SingleAccountTemplateDataTests {

	private static final LocalDate FY_2024 = LocalDate.of(2024, 7, 1);

	private static Money money(String amount) {
		return new Money(new BigDecimal(amount), Money.AUSTRALIAN, Money.DOLLAR_SYMBOL);
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, money(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual.amount());
	}

	private static Account account(String fullName, String balance, boolean isShares) {
		String[] parts = fullName.split(":");
		return new Account(parts[parts.length - 1], fullName, parts[0], money(balance), isShares, null);
	}

	private static Transaction transaction(LocalDate asAt) {
		return new Transaction(asAt, "Opening", money("10"), "Assets:Cash:Checking", "Equity:Opening Balances", false, Money.ZERO);
	}

	private static SingleAccountTemplateData data(String accountName, String balance, boolean isShares, boolean allTransactions, List<Transaction> transactions) {
		return new SingleAccountTemplateData(accountName, account(accountName, balance, isShares), transactions, FY_2024, allTransactions);
	}

	private static SingleAccountTemplateData data(String accountName, String balance, boolean allTransactions) {
		return data(accountName, balance, false, allTransactions, List.of());
	}

	@Test
	void breadcrumbSplitsAccountNameOnColons() {
		assertEquals(List.of("Assets", "Cash", "Checking"), data("Assets:Cash:Checking", "0", false).breadcrumb());
	}

	@Test
	void breadcrumbOfTopLevelNameHasOneEntry() {
		assertEquals(List.of("Assets"), data("Assets", "0", false).breadcrumb());
	}

	@Test
	void descriptionSaysBalanceForCashAccounts() {
		assertEquals("Checking With Balance ", data("Assets:Cash:Checking", "0", false).description());
	}

	@Test
	void descriptionSaysWorthForShareAccounts() {
		SingleAccountTemplateData data = data("Assets:Shares:VAS", "0", true, false, List.of());

		assertEquals("VAS Worth ", data.description());
		assertTrue(data.isShareAccount());
	}

	@Test
	void isShareAccountFollowsTheAccount() {
		assertFalse(data("Assets:Cash:Checking", "0", false).isShareAccount());
	}

	@Test
	void financialPeriodForOneYearUsesFinancialYearStart() {
		assertEquals("2024 - 2025", data("Assets:Cash:Checking", "0", false).financialPeriod());
	}

	@Test
	void financialPeriodForOneYearIgnoresTransactionDates() {
		SingleAccountTemplateData data = data("Assets:Cash:Checking", "0", false, false, List.of(transaction(LocalDate.of(2019, 3, 1))));

		assertEquals("2024 - 2025", data.financialPeriod());
	}

	@Test
	void financialPeriodForAllTransactionsStartsAtFirstTransactionYear() {
		List<Transaction> transactions = List.of(transaction(LocalDate.of(2019, 3, 1)), transaction(LocalDate.of(2022, 8, 1)));

		assertEquals("2019 - 2025", data("Assets:Cash:Checking", "0", false, true, transactions).financialPeriod());
	}

	@Test
	void financialPeriodForAllTransactionsUsesListOrderNotEarliestDate() {
		List<Transaction> transactions = List.of(transaction(LocalDate.of(2022, 8, 1)), transaction(LocalDate.of(2019, 3, 1)));

		assertEquals("2022 - 2025", data("Assets:Cash:Checking", "0", false, true, transactions).financialPeriod());
	}

	@Test
	void financialPeriodForAllTransactionsWithNoTransactionsThrows() {
		SingleAccountTemplateData data = data("Assets:Cash:Checking", "0", true);

		assertThrows(NoSuchElementException.class, data::financialPeriod);
	}

	@ParameterizedTest
	@ValueSource(strings = {"Assets:Cash:Checking", "Liabilities:Credit Card:Visa", "Equity:Opening Balances", "Income:Employment:Salary", "Expenses:Food:Groceries"})
	void showRunningTotalWhenShowingAllTransactions(String accountName) {
		assertTrue(data(accountName, "0", true).showRunningTotal());
	}

	@ParameterizedTest
	@CsvSource({
			"Income:Employment:Salary, true",
			"Expenses:Food:Groceries, true",
			"Assets:Cash:Checking, false",
			"Liabilities:Credit Card:Visa, false",
			"Equity:Opening Balances, false",
			"income:Employment:Salary, false"
	})
	void showRunningTotalForOneYearOnlyForIncomeAndExpenses(String accountName, boolean expected) {
		assertEquals(expected, data(accountName, "0", false).showRunningTotal());
	}

	@ParameterizedTest
	@CsvSource({
			"Income:Employment:Salary, true",
			"Expenses:Food:Groceries, true",
			"Equity:Opening Balances, true",
			"Assets:Cash:Checking, false",
			"Liabilities:Credit Card:Visa, false",
			"expenses:Food:Groceries, false",
			"IncomeTax:Refund, false"
	})
	void isAmountOnlyForIncomeExpensesAndEquity(String accountName, boolean expected) {
		assertEquals(expected, data(accountName, "0", false).isAmountOnly());
	}

	@Test
	void isAmountOnlyDoesNotDependOnAllTransactions() {
		assertTrue(data("Equity:Opening Balances", "0", true).isAmountOnly());
		assertFalse(data("Assets:Cash:Checking", "0", true).isAmountOnly());
	}

	@ParameterizedTest
	@CsvSource({
			"Assets:Cash:Checking, -250.50, 250.50",
			"Assets:Cash:Checking, 250.50, 250.50",
			"Income:Employment:Salary, -5000, 5000",
			"Income:Employment:Salary, 5000, 5000"
	})
	void balanceIsPositiveForAssetsAndIncome(String accountName, String balance, String expected) {
		assertMoney(expected, data(accountName, balance, false).balance());
	}

	@ParameterizedTest
	@CsvSource({
			"Expenses:Food:Groceries, 120.25",
			"Expenses:Food:Groceries, -120.25",
			"Liabilities:Credit Card:Visa, -800",
			"Liabilities:Credit Card:Visa, 800",
			"Equity:Opening Balances, -1000",
			"assets:Cash:Checking, -250.50"
	})
	void balanceKeepsItsSignForOtherAccounts(String accountName, String balance) {
		assertMoney(balance, data(accountName, balance, false).balance());
	}
}
