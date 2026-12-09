package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RunningTotalerTests {

	private static Transaction tx(String amount) {
		return new Transaction(LocalDate.of(2026, 1, 1), "note", new Money(amount),
				"Assets:Bank", "Income:Salary", false, Money.ZERO);
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, new Money(expected).compareTo(actual),
				() -> "expected " + expected + " but was " + actual.amount());
	}

	@Test
	void firstIndexReturnsFirstAmount() {
		RunningTotaler totaler = new RunningTotaler("Assets:Bank");
		List<Transaction> transactions = List.of(tx("100.50"), tx("20"));

		assertMoney("100.50", totaler.calculateTotal(1, transactions));
	}

	@Test
	void laterIndexesAccumulateInOrder() {
		RunningTotaler totaler = new RunningTotaler("Assets:Bank");
		List<Transaction> transactions = List.of(tx("100"), tx("-30.25"), tx("10"));

		assertMoney("100", totaler.calculateTotal(1, transactions));
		assertMoney("69.75", totaler.calculateTotal(2, transactions));
		assertMoney("79.75", totaler.calculateTotal(3, transactions));
	}

	@Test
	void negativeTotalsAreKeptForNonIncomeAccounts() {
		RunningTotaler totaler = new RunningTotaler("Liabilities:CreditCard");
		List<Transaction> transactions = List.of(tx("-50"), tx("-25"));

		assertMoney("-50", totaler.calculateTotal(1, transactions));
		assertMoney("-75", totaler.calculateTotal(2, transactions));
	}

	@Test
	void incomeAccountsReturnAbsoluteTotal() {
		RunningTotaler totaler = new RunningTotaler("Income:Salary");
		List<Transaction> transactions = List.of(tx("-1000"), tx("-500"), tx("200"));

		assertMoney("1000", totaler.calculateTotal(1, transactions));
		assertMoney("1500", totaler.calculateTotal(2, transactions));
		assertMoney("1300", totaler.calculateTotal(3, transactions));
	}

	@Test
	void incomeAbsDoesNotChangeTheStoredSignedTotal() {
		RunningTotaler totaler = new RunningTotaler("Income:Salary");
		List<Transaction> transactions = List.of(tx("-100"), tx("150"));

		assertMoney("100", totaler.calculateTotal(1, transactions));
		// The running total is -100 + 150 = 50, not abs(-100) + 150 = 250.
		assertMoney("50", totaler.calculateTotal(2, transactions));
	}

	@Test
	void incomePrefixMatchIsCaseSensitiveAndNeedsTheColon() {
		List<Transaction> transactions = List.of(tx("-10"));

		assertMoney("-10", new RunningTotaler("income:Salary").calculateTotal(1, transactions));
		assertMoney("-10", new RunningTotaler("Income").calculateTotal(1, transactions));
		assertMoney("-10", new RunningTotaler("IncomeTax:Refund").calculateTotal(1, transactions));
	}

	@Test
	void defaultConstructorKeepsSignedTotals() {
		RunningTotaler totaler = new RunningTotaler();
		List<Transaction> transactions = List.of(tx("-10"), tx("-5"));

		assertMoney("-10", totaler.calculateTotal(1, transactions));
		assertMoney("-15", totaler.calculateTotal(2, transactions));
	}

	@Test
	void indexOneResetsTheTotalSoTheTotalerCanBeReused() {
		RunningTotaler totaler = new RunningTotaler("Assets:Bank");
		List<Transaction> first = List.of(tx("100"), tx("50"));
		List<Transaction> second = List.of(tx("7"), tx("3"));

		totaler.calculateTotal(1, first);
		assertMoney("150", totaler.calculateTotal(2, first));

		assertMoney("7", totaler.calculateTotal(1, second));
		assertMoney("10", totaler.calculateTotal(2, second));
	}

	@Test
	void startingAfterIndexOneFailsBecauseThereIsNoTotalYet() {
		RunningTotaler totaler = new RunningTotaler("Assets:Bank");
		List<Transaction> transactions = List.of(tx("1"), tx("2"));

		assertThrows(NullPointerException.class, () -> totaler.calculateTotal(2, transactions));
	}

	@Test
	void indexOneOnEmptyListFails() {
		RunningTotaler totaler = new RunningTotaler("Assets:Bank");

		assertThrows(java.util.NoSuchElementException.class, () -> totaler.calculateTotal(1, List.of()));
	}
}
