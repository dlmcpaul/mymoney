package com.hz.mymoney.data.models.coa;

import com.hz.mymoney.data.models.Money;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.SortedSet;
import java.util.TreeSet;

import static com.hz.mymoney.configuration.AccountConstants.*;
import static org.junit.jupiter.api.Assertions.*;

class AccountTests {

	private static final LocalDate JAN = LocalDate.of(2024, 1, 15);
	private static final LocalDate FEB = LocalDate.of(2024, 2, 15);
	private static final LocalDate MAR = LocalDate.of(2024, 3, 15);
	private static final LocalDate APR = LocalDate.of(2024, 4, 15);

	private static Money money(String amount) {
		return new Money(amount);
	}

	private static Movement movement(LocalDate date, String amount) {
		return new Movement(date, "Assets:Bank", "Transfer", money(amount), Money.ONE, "", false, Money.ZERO, null);
	}

	private static Movement shareMovement(LocalDate date, String amount, String price, String commission, String code, boolean split) {
		return new Movement(date, "Assets:Bank", "Trade", money(amount), money(price), code, split, money(commission), null);
	}

	private static Movement fundMovement(LocalDate date, String source, String description, String amount) {
		return new Movement(date, source, description, money(amount), Money.ONE, "XYZ", false, Money.ZERO, null);
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, money(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual.amount());
	}

	private static InvestmentHistory history(String code, Object... dateValuePairs) {
		SortedSet<InvestmentHistoryEntry> entries = new TreeSet<>();
		for (int i = 0; i < dateValuePairs.length; i += 2) {
			entries.add(new InvestmentHistoryEntry((LocalDate) dateValuePairs[i], money((String) dateValuePairs[i + 1])));
		}
		return new InvestmentHistory(Map.of(code, entries));
	}

	// --- Totals ---

	@Test
	void nonShareTotalAddsEachMovement() {
		Account account = new Account("Assets:Bank", false, movement(JAN, "100"));
		account.addMovement(movement(FEB, "-30.50"));

		assertMoney("69.50", account.getTotalAmount());
	}

	@Test
	void listConstructorSumsAllMovements() {
		Account account = new Account("Assets:Bank", false, List.of(movement(JAN, "10"), movement(FEB, "20.25"), movement(MAR, "-5")));

		assertMoney("25.25", account.getTotalAmount());
		assertEquals(2, account.getTotalAmount().getScale());
	}

	@Test
	void addMovementsRecalculatesTotal() {
		Account account = new Account("Assets:Bank", false, movement(JAN, "10"));
		account.addMovements(List.of(movement(FEB, "5"), movement(MAR, "1")));

		assertMoney("16", account.getTotalAmount());
		assertEquals(3, account.getMovementsAsList().size());
	}

	@Test
	void shareSplitReplacesRunningShareCount() {
		Account account = new Account("Assets:Shares:abc", true, shareMovement(JAN, "100", "2", "0", "ABC", false));
		account.addMovement(shareMovement(FEB, "200", "0", "0", "ABC", true));
		account.addMovement(shareMovement(MAR, "50", "2", "0", "ABC", false));

		assertMoney("250", account.getTotalAmount());
		assertEquals(2, account.getTotalAmount().getScale());
	}

	@Test
	void shareListConstructorAppliesSplitsInDateOrderWhenGivenInDateOrder() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(JAN, "100", "2", "0", "ABC", false),
				shareMovement(FEB, "300", "0", "0", "ABC", true),
				shareMovement(MAR, "-50", "2", "0", "ABC", false)));

		assertMoney("250", account.getTotalAmount());
	}

	@Test
	void shareListTotalAppliesSplitsInDateOrderWhateverTheInsertionOrder() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(MAR, "-50", "2", "0", "ABC", false),
				shareMovement(JAN, "100", "2", "0", "ABC", false),
				shareMovement(FEB, "300", "0", "0", "ABC", true)));

		assertMoney("250", account.getTotalAmount());
	}

	@Test
	void addingAMovementBeforeAnExistingSplitDoesNotChangeTheShareCount() {
		Account account = new Account("Assets:Shares:abc", true, shareMovement(FEB, "300", "0", "0", "ABC", true));
		account.addMovement(shareMovement(MAR, "-50", "2", "0", "ABC", false));
		account.addMovement(shareMovement(JAN, "100", "2", "0", "ABC", false));

		assertMoney("250", account.getTotalAmount());
		assertEquals(2, account.getTotalAmount().getScale());
	}

	@Test
	void addingASplitBeforeExistingMovementsKeepsTheLaterMovements() {
		Account account = new Account("Assets:Shares:abc", true, shareMovement(JAN, "100", "2", "0", "ABC", false));
		account.addMovement(shareMovement(MAR, "-50", "2", "0", "ABC", false));
		account.addMovement(shareMovement(FEB, "300", "0", "0", "ABC", true));

		assertMoney("250", account.getTotalAmount());
	}

	@Test
	void shareBalanceAppliesSplitsInDateOrderWhateverTheInsertionOrder() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(MAR, "-50", "2", "0", "ABC", false),
				shareMovement(JAN, "100", "2", "0", "ABC", false),
				shareMovement(FEB, "300", "0", "0", "ABC", true)));

		assertMoney("500", account.getBalance(MAR, history("ABC", JAN, "2.00")));
	}

	// --- Movement access ---

	@Test
	void firstMovementAndCodeComeFromEarliestMovement() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(FEB, "10", "1", "0", "LATER", false),
				shareMovement(JAN, "10", "1", "0", "EARLY", false)));

		assertEquals(JAN, account.getFirstMovement().date());
		assertEquals("EARLY", account.getCode());
	}

	@Test
	void lastMovementIsLatestWhenAddedInDateOrder() {
		Account account = new Account("Assets:Bank", false, List.of(movement(JAN, "1"), movement(FEB, "1"), movement(MAR, "1")));

		assertEquals(MAR, account.getLastMovement().date());
	}

	@Test
	void lastMovementIsLatestDateWhateverTheInsertionOrder() {
		Account account = new Account("Assets:Bank", false, List.of(movement(MAR, "1"), movement(JAN, "1"), movement(FEB, "1")));

		assertEquals(MAR, account.getLastMovement().date());
	}

	@Test
	void movementsAsListAreInDateOrderWhateverTheInsertionOrder() {
		Account account = new Account("Assets:Bank", false, List.of(movement(MAR, "1"), movement(APR, "1"), movement(JAN, "1"), movement(FEB, "1")));

		assertEquals(List.of(JAN, FEB, MAR, APR), account.getMovementsAsList().stream().map(Movement::date).toList());
	}

	@Test
	void emptyAccountHasNoMovements() {
		Account account = new Account("Assets:Bank", false, List.of());

		assertFalse(account.hasMovements());
		assertNull(account.getFirstMovement());
		assertMoney("0", account.getTotalAmount());
		assertThrows(NoSuchElementException.class, account::getCode);
		assertThrows(NoSuchElementException.class, account::getLastMovement);
	}

	@Test
	void hasMovementPriorIncludesEndDate() {
		Account account = new Account("Assets:Bank", false, movement(FEB, "1"));

		assertTrue(account.hasMovementPrior(FEB));
		assertTrue(account.hasMovementPrior(MAR));
		assertFalse(account.hasMovementPrior(FEB.minusDays(1)));
	}

	@Test
	void hasMovementBetweenIncludesBothEnds() {
		Account account = new Account("Assets:Bank", false, movement(FEB, "1"));

		assertTrue(account.hasMovementBetween(FEB, MAR));
		assertTrue(account.hasMovementBetween(JAN, FEB));
		assertFalse(account.hasMovementBetween(FEB.plusDays(1), MAR));
		assertFalse(account.hasMovementBetween(JAN, FEB.minusDays(1)));
	}

	@Test
	void getMovementsAsAtExcludesLaterMovementsAndLeavesAccountUnchanged() {
		Account account = new Account("Assets:Bank", false, List.of(movement(JAN, "1"), movement(FEB, "1"), movement(MAR, "1")));

		assertEquals(2, account.getMovements(FEB).size());
		assertEquals(3, account.getMovementsAsList().size());
	}

	@Test
	void getMovementsBetweenIsInclusive() {
		Account account = new Account("Assets:Bank", false, List.of(movement(JAN, "1"), movement(FEB, "1"), movement(MAR, "1"), movement(APR, "1")));

		assertEquals(2, account.getMovementsBetween(FEB, MAR).size());
	}

	@Test
	void getMovementsForCodeKeepsOnlyThatCode() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(JAN, "1", "1", "0", "ABC", false),
				shareMovement(FEB, "1", "1", "0", "XYZ", false),
				shareMovement(MAR, "1", "1", "0", "ABC", false)));

		assertEquals(2, account.getMovementsForCode("ABC").size());
		assertEquals(0, account.getMovementsForCode("NOPE").size());
		assertEquals(3, account.getMovementsAsList().size());
	}

	// --- Copy constructors ---

	@Test
	void asAtCopyKeepsEarlierMovementsAndRecalculatesTotal() {
		Account source = new Account("Assets:Bank", false, List.of(movement(JAN, "10"), movement(FEB, "20"), movement(MAR, "40")));

		Account copy = new Account(source, FEB);

		assertEquals("Assets:Bank", copy.getName());
		assertFalse(copy.isShareAccount());
		assertEquals(2, copy.getMovementsAsList().size());
		assertMoney("30", copy.getTotalAmount());
		assertMoney("70", source.getTotalAmount());
	}

	@Test
	void betweenCopyKeepsMovementsInRangeAndRecalculatesTotal() {
		Account source = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(JAN, "10", "1", "0", "ABC", false),
				shareMovement(FEB, "20", "1", "0", "ABC", false),
				shareMovement(MAR, "40", "1", "0", "ABC", false)));

		Account copy = new Account(source, FEB, MAR);

		assertTrue(copy.isShareAccount());
		assertMoney("60", copy.getTotalAmount());
	}

	// --- Balance ---

	@Test
	void nonShareBalanceSumsMovementsUpToEndDateInclusive() {
		Account account = new Account("Assets:Bank", false, List.of(movement(JAN, "10"), movement(FEB, "20"), movement(MAR, "40")));

		assertMoney("30", account.getBalance(FEB, null));
	}

	@Test
	void shareBalanceValuesHoldingsAtLatestPriceBeforeEndDate() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(JAN, "100", "1", "0", "ABC", false),
				shareMovement(FEB, "50", "1", "0", "ABC", false),
				shareMovement(APR, "1000", "1", "0", "ABC", false)));
		InvestmentHistory history = history("ABC", JAN, "2.00", MAR, "3.00");

		assertMoney("450", account.getBalance(MAR.plusDays(1), history));
	}

	@Test
	void shareBalanceSplitResetsHoldings() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(JAN, "100", "1", "0", "ABC", false),
				shareMovement(FEB, "400", "0", "0", "ABC", true)));
		InvestmentHistory history = history("ABC", JAN, "3.00");

		assertMoney("1200", account.getBalance(MAR, history));
	}

	@Test
	void shareBalanceIsZeroWhenCodeHasNoPrice() {
		Account account = new Account("Assets:Shares:abc", true, shareMovement(JAN, "100", "1", "0", "ABC", false));

		assertMoney("0", account.getBalance(MAR, history("OTHER", JAN, "5.00")));
	}

	// --- Cost base ---

	@Test
	void shareCostBaseCountsPurchasesWithCommission() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(JAN, "100", "2", "10", "ABC", false),
				shareMovement(FEB, "-50", "3", "10", "ABC", false)));

		assertMoney("210", account.getCostBase());
	}

	@Test
	void fundCostBaseCountsOpeningBalancesAndReinvestments() {
		Account account = new Account(FUND_ACCOUNTS + "xyz", false, List.of(
				fundMovement(JAN, EQUITY_FUND_OPENING_BALANCE.toUpperCase(), "Start", "1000"),
				fundMovement(FEB, REINVESTMENT_INCOME, "Distribution", "50"),
				fundMovement(MAR, "Assets:Bank", OPENING_BALANCE_DESCRIPTION + " MEF", "200"),
				fundMovement(APR, "Assets:Bank", "Top up", "300"),
				fundMovement(APR, EQUITY_FUND_OPENING_BALANCE, "Adjustment", "-25")));

		assertMoney("1250", account.getCostBase());
	}

	@Test
	void otherAccountsHaveNoCostBaseOrSales() {
		Account account = new Account("Assets:Bank", false, movement(JAN, "-100"));

		assertMoney("0", account.getCostBase());
		assertMoney("0", account.getSales());
	}

	// --- Sales ---

	@Test
	void shareSalesAreSaleValueLessCommission() {
		Account account = new Account("Assets:Shares:abc", true, List.of(
				shareMovement(JAN, "100", "2", "10", "ABC", false),
				shareMovement(FEB, "-50", "3", "10", "ABC", false)));

		assertMoney("140", account.getSales());
	}

	@Test
	void fundSalesCountOnlyNegativeShareSoldMovements() {
		Account account = new Account(FUND_ACCOUNTS + "xyz", false, List.of(
				fundMovement(JAN, "Assets:Bank", SHARES_SOLD_DESCRIPTION + " XYZ", "-400"),
				fundMovement(FEB, "Assets:Bank", SHARES_SOLD_DESCRIPTION.toLowerCase() + " XYZ", "-100"),
				fundMovement(MAR, "Assets:Bank", "Withdrawal", "-75"),
				fundMovement(APR, "Assets:Bank", SHARES_SOLD_DESCRIPTION + " XYZ", "60")));

		assertMoney("400", account.getSales());
	}

	// --- Names ---

	@Test
	void categoryIsLastPartForTwoPartNames() {
		assertEquals("Food", new Account("Expenses:Food", false, movement(JAN, "1")).getCategory());
	}

	@Test
	void categoryIsSecondPartForLongerNames() {
		assertEquals("Food", new Account("Expenses:Food:Groceries:Fruit", false, movement(JAN, "1")).getCategory());
	}

	@Test
	void categoryIsEmptyWithoutColon() {
		assertEquals("", new Account("Equity", false, movement(JAN, "1")).getCategory());
	}

	@Test
	void simpleNameCapitalisesLastPart() {
		assertEquals("Groceries", new Account("Expenses:Food:groceries", false, movement(JAN, "1")).getSimpleName());
		assertEquals("Cash", new Account("cash", false, movement(JAN, "1")).getSimpleName());
		assertEquals("X", new Account("Expenses:x", false, movement(JAN, "1")).getSimpleName());
	}

	@Test
	void simpleNameForSharesShowsShareCount() {
		Account account = new Account("Assets:Shares:abc", true, shareMovement(JAN, "12.5", "1", "0", "ABC", false));

		assertEquals("12.5 shares in Abc", account.getSimpleName());
	}

	@Test
	void simpleNameForWarrants() {
		Account account = new Account("Assets:Shares:cpx", true, shareMovement(JAN, "100", "1", "0", "CPXXMV", false));

		assertEquals("100 Cpx warrants", account.getSimpleName());
	}

	@Test
	void simpleNameForOptions() {
		Account account = new Account("Assets:Shares:abco", true, shareMovement(JAN, "100", "1", "0", "ABCO", false));

		assertEquals("100 options (ABCO) for ABC", account.getSimpleName());
	}

	@Test
	void fourLetterCodeNotEndingInOIsAShare() {
		Account account = new Account("Assets:Shares:abcd", true, shareMovement(JAN, "100", "1", "0", "ABCD", false));

		assertEquals("100 shares in Abcd", account.getSimpleName());
	}

	@Test
	void simpleNameForManagedFund() {
		Account account = new Account(FUND_ACCOUNTS.toLowerCase() + "xyz", false, movement(JAN, "1"));

		assertEquals("Xyz Fund", account.getSimpleName());
	}

	// --- Identity ---

	@Test
	void equalityAndOrderingUseNameOnly() {
		Account a = new Account("Assets:Bank", false, movement(JAN, "1"));
		Account sameName = new Account("Assets:Bank", true, movement(FEB, "99"));
		Account other = new Account("Assets:Cash", false, movement(JAN, "1"));

		assertEquals(a, sameName);
		assertEquals(a.hashCode(), sameName.hashCode());
		assertEquals(0, a.compareTo(sameName));
		assertNotEquals(a, other);
		assertTrue(a.compareTo(other) < 0);
		assertNotEquals(a, "Assets:Bank");
		assertNotEquals(null, a);
	}
}
