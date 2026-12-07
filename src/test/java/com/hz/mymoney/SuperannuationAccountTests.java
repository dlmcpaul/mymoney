package com.hz.mymoney;

import com.hz.mymoney.configuration.AccountConstants;
import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.Movement;
import com.hz.mymoney.ui.models.SuperannuationAccount;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.PriorityQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuperannuationAccountTests {

	private static final LocalDate OPENED = LocalDate.of(2020, 7, 1);
	private static final String FUND = "Assets:Superannuation:Fund";
	private static final String OTHER_FUND = "Assets:Superannuation:Other Fund";
	private static final String OPENING = AccountConstants.EQUITY_SUPER_OPENING_BALANCE + ":Fund";
	private static final String BANK = "Assets:Bank";

	private static Movement movement(String sourceAccount, String amount) {
		return movement(sourceAccount, amount, null);
	}

	private static Movement movement(String sourceAccount, String amount, String note) {
		return new Movement(OPENED, sourceAccount, "Movement", new Money(amount), Money.ONE, "", false, Money.ZERO, note);
	}

	private static Movement contribution(String amount) {
		return movement(BANK, amount, AccountConstants.SUPER_CONTRIBUTION_NOTE);
	}

	private static SuperannuationAccount account(String balance, LocalDate closingDate, Movement... movements) {
		return new SuperannuationAccount("Fund", FUND, new Money(balance), OPENED, closingDate,
				new PriorityQueue<>(Arrays.asList(movements)));
	}

	private static SuperannuationAccount account(Movement... movements) {
		return account("0", OPENED.plusDays(365), movements);
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, new BigDecimal(expected).compareTo(actual.amount()),
				() -> "expected " + expected + " but was " + actual.amount());
	}

	private static void assertDecimal(String expected, BigDecimal actual) {
		assertEquals(0, new BigDecimal(expected).compareTo(actual),
				() -> "expected " + expected + " but was " + actual);
	}

	@Test
	void recordAccessorsReturnConstructorValues() {
		SuperannuationAccount account = account("1500", OPENED.plusDays(10));
		assertEquals("Fund", account.name());
		assertEquals(FUND, account.fullName());
		assertMoney("1500", account.balance());
		assertEquals(OPENED, account.openingDate());
		assertEquals(OPENED.plusDays(10), account.closingDate());
		assertTrue(account.movements().isEmpty());
	}

	@Nested
	class Totals {

		@Test
		void emptyMovementsGiveZeroForEveryTotal() {
			SuperannuationAccount account = account();
			assertMoney("0", account.contributions());
			assertMoney("0", account.earnings());
			assertMoney("0", account.losses());
			assertMoney("0", account.openingBalance());
			assertMoney("0", account.taxes());
			assertMoney("0", account.insurance());
			assertMoney("0", account.fees());
			assertMoney("0", account.transfersOut());
			assertMoney("0", account.adminCosts());
		}

		@Test
		void totalsAreRoundedToTwoDecimalPlaces() {
			SuperannuationAccount account = account(movement(AccountConstants.SUPER_RETURNS, "10.005"),
					movement(AccountConstants.SUPER_RETURNS, "0.001"));
			assertEquals(2, account.earnings().getScale());
			assertMoney("10.01", account.earnings());
		}

		@Test
		void contributionsIncludeNotedContributionsAndTransfersIn() {
			SuperannuationAccount account = account(contribution("500"), contribution("250.50"),
					movement(OTHER_FUND, "1000"));
			assertMoney("1750.50", account.contributions());
		}

		@Test
		void contributionsUseAbsoluteValueOfNotedContributions() {
			assertMoney("300", account(contribution("-300")).contributions());
		}

		@Test
		void contributionNoteIsCaseInsensitive() {
			Movement upper = movement(BANK, "100", AccountConstants.SUPER_CONTRIBUTION_NOTE.toUpperCase());
			assertMoney("100", account(upper).contributions());
		}

		@Test
		void contributionsExcludeOtherMovements() {
			SuperannuationAccount account = account(movement(BANK, "100"), movement(BANK, "100", "Other note"),
					movement(OTHER_FUND, "-400"), movement(AccountConstants.SUPER_RETURNS, "50"));
			assertMoney("0", account.contributions());
		}

		@Test
		void earningsKeepTheirSign() {
			SuperannuationAccount account = account(movement(AccountConstants.SUPER_RETURNS, "120"),
					movement(AccountConstants.SUPER_RETURNS, "-20"), movement(BANK, "999"));
			assertMoney("100", account.earnings());
		}

		@Test
		void lossesAreReportedAsAPositiveAmount() {
			SuperannuationAccount account = account(movement(AccountConstants.SUPER_LOSSES, "-75"),
					movement(AccountConstants.SUPER_LOSSES, "-25"));
			assertMoney("100", account.losses());
		}

		@Test
		void openingBalanceMatchesAnyAccountUnderTheOpeningBalancePrefix() {
			SuperannuationAccount account = account(movement(OPENING, "1000"),
					movement(AccountConstants.EQUITY_SUPER_OPENING_BALANCE.toUpperCase(), "500"));
			assertMoney("1500", account.openingBalance());
		}

		@Test
		void adminCostsAreTaxesPlusInsurancePlusFees() {
			SuperannuationAccount account = account(movement(AccountConstants.SUPER_TAXES, "-15"),
					movement(AccountConstants.SUPER_INSURANCE, "-30"), movement(AccountConstants.SUPER_FEES, "-5.25"),
					movement(AccountConstants.SUPER_LOSSES, "-1000"));
			assertMoney("15", account.taxes());
			assertMoney("30", account.insurance());
			assertMoney("5.25", account.fees());
			assertMoney("50.25", account.adminCosts());
		}

		@Test
		void transfersOutAreUnclassifiedNegativeMovements() {
			SuperannuationAccount account = account(movement(OTHER_FUND, "-800"), movement(BANK, "-200"),
					movement(OTHER_FUND, "500"));
			assertMoney("1000", account.transfersOut());
		}

		@Test
		void transfersOutExcludeCostsAndLosses() {
			SuperannuationAccount account = account(movement(AccountConstants.SUPER_TAXES, "-1"),
					movement(AccountConstants.SUPER_INSURANCE, "-2"), movement(AccountConstants.SUPER_FEES, "-3"),
					movement(AccountConstants.SUPER_LOSSES, "-4"));
			assertMoney("0", account.transfersOut());
		}
	}

	@Nested
	class IsClosed {

		@Test
		void zeroBalanceIsClosed() {
			assertTrue(account("0", OPENED).isClosed());
		}

		@Test
		void nonZeroBalanceIsOpen() {
			assertFalse(account("0.01", OPENED).isClosed());
			assertFalse(account("-5", OPENED).isClosed());
		}
	}

	@Nested
	class YearlyReturn {

		@Test
		void zeroWhenThereIsNoOpeningBalanceOrContributions() {
			SuperannuationAccount account = account("500", OPENED.plusDays(365), movement(AccountConstants.SUPER_RETURNS, "500"));
			assertEquals(BigDecimal.ZERO, account.yearlyReturn());
		}

		@Test
		void openAccountUsesCurrentBalance() {
			SuperannuationAccount account = account("1100", OPENED.plusDays(365), movement(OPENING, "1000"));
			assertDecimal("0.1", account.yearlyReturn());
		}

		@Test
		void contributionsAreAddedToTheStartingAmount() {
			SuperannuationAccount account = account("2200", OPENED.plusDays(365), movement(OPENING, "1000"),
					contribution("1000"));
			assertDecimal("0.1", account.yearlyReturn());
		}

		@Test
		void closedAccountUsesTransfersOutAsTheClosingBalance() {
			SuperannuationAccount account = account("0", OPENED.plusDays(365), movement(OPENING, "1000"),
					movement(OTHER_FUND, "-1200"));
			assertDecimal("0.2", account.yearlyReturn());
		}

		@Test
		void lossIsANegativeReturn() {
			SuperannuationAccount account = account("900", OPENED.plusDays(365), movement(OPENING, "1000"));
			assertDecimal("-0.1", account.yearlyReturn());
		}

		@Test
		void returnIsSpreadEvenlyOverWholeYears() {
			SuperannuationAccount account = account("1100", OPENED.plusDays(730), movement(OPENING, "1000"));
			assertDecimal("0.05", account.yearlyReturn());
		}

		@Test
		void partYearsRoundUpToAWholeYear() {
			assertDecimal("0.1", account("1100", OPENED.plusDays(200), movement(OPENING, "1000")).yearlyReturn());
			assertDecimal("0.05", account("1100", OPENED.plusDays(366), movement(OPENING, "1000")).yearlyReturn());
		}

		@Test
		void sameDayOpenAndCloseCountsAsOneYear() {
			assertDecimal("0.1", account("1100", OPENED, movement(OPENING, "1000")).yearlyReturn());
		}

		@Test
		void sameDayOpenAndCloseWithContributionsCountsAsOneYear() {
			assertDecimal("0.1", account("1100", OPENED, contribution("1000")).yearlyReturn());
		}

		@Test
		void closingDateBeforeOpeningDateCountsAsOneYear() {
			assertDecimal("0.1", account("1100", OPENED.minusDays(30), movement(OPENING, "1000")).yearlyReturn());
		}

		@Test
		void resultIsRoundedToFourDecimalPlaces() {
			BigDecimal result = account("4000", OPENED.plusDays(365), movement(OPENING, "3000")).yearlyReturn();
			assertEquals(new BigDecimal("0.3333"), result);
		}
	}
}
