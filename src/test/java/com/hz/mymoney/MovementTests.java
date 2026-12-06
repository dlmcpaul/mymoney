package com.hz.mymoney;

import com.hz.mymoney.configuration.AccountConstants;
import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.Movement;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MovementTests {

	private static final LocalDate DATE = LocalDate.of(2024, 7, 15);

	private static Movement movement(LocalDate date, String sourceAccount, String description, Money amount,
									 Money price, String code, String note) {
		return new Movement(date, sourceAccount, description, amount, price, code, false, Money.ZERO, note);
	}

	private static Movement onDate(LocalDate date) {
		return movement(date, "Assets:Shares:VAS", "Buy VAS", new Money("10"), new Money("100"), "VAS", null);
	}

	private static Movement fromAccount(String sourceAccount, String amount) {
		return movement(DATE, sourceAccount, "Super movement", new Money(amount), Money.ONE, "", null);
	}

	private static Movement withCode(String sourceAccount, String description, String code) {
		return movement(DATE, sourceAccount, description, new Money("10"), Money.ONE, code, null);
	}

	private static Movement withNote(String note) {
		return movement(DATE, "Assets:Bank", "Transfer from savings", new Money("100"), Money.ONE, "", note);
	}

	@Nested
	class GetValue {

		@Test
		void getValueWithNonAudPriceUsesPriceCurrency() {
			Money units = new Money("100", "AAPL", "");
			Money price = new Money("2.6", Money.USA);
			Movement movement = new Movement(LocalDate.of(2024, 7, 1), "Assets:Shares:AAPL", "Buy AAPL",
					units, price, "AAPL", false, Money.ZERO, null);

			Money value = movement.getValue();

			assertEquals(0, new BigDecimal("260").compareTo(value.amount()));
			assertEquals(Money.USA, value.currency());
			assertEquals(Money.DOLLAR_SYMBOL, value.currencySymbol());
			assertEquals(new Money("260.0", Money.USA), value);
		}

		@Test
		void getValueWithAudPriceMultipliesAmountByPrice() {
			Movement movement = movement(DATE, "Assets:Shares:VAS", "Buy VAS",
					new Money("12.5", "VAS", ""), new Money("98.40"), "VAS", null);

			assertEquals(new Money("1230.00"), movement.getValue());
		}

		@Test
		void getValueOfNegativeAmountIsNegative() {
			Movement movement = movement(DATE, "Assets:Shares:VAS", "Sell VAS",
					new Money("-5", "VAS", ""), new Money("100"), "VAS", null);

			assertTrue(movement.getValue().isNegative());
			assertEquals(new Money("-500"), movement.getValue());
		}

		@Test
		void getValueWithNewPriceIgnoresRecordedPrice() {
			Movement movement = movement(DATE, "Assets:Shares:AAPL", "Buy AAPL",
					new Money("100", "AAPL", ""), new Money("2.6", Money.USA), "AAPL", null);

			Money value = movement.getValue(new Money("3.1", Money.EURO));

			assertEquals(new Money("310", Money.EURO), value);
			assertEquals(Money.EURO_SYMBOL, value.currencySymbol());
		}
	}

	@Nested
	class Note {

		@Test
		void returnsNoteWhenPresent() {
			assertEquals("Monthly top up", withNote("Monthly top up").getNote());
		}

		@Test
		void fallsBackToDescriptionWhenNoteIsNull() {
			assertEquals("Transfer from savings", withNote(null).getNote());
		}
	}

	@Nested
	class Code {

		@Test
		void returnsExplicitCodeWhenSet() {
			assertEquals("VGS", withCode("Assets:Shares", "Buy VAS", "VGS").code());
		}

		@Test
		void usesLastSegmentOfFundAccount() {
			String account = AccountConstants.FUND_ACCOUNTS + "Vanguard";
			assertEquals("Vanguard", withCode(account, "Buy units", "").code());
		}

		@Test
		void fundAccountMatchIsCaseInsensitive() {
			String account = AccountConstants.FUND_ACCOUNTS.toUpperCase() + "Hostplus";
			assertEquals("Hostplus", withCode(account, "Buy units", "").code());
		}

		@ParameterizedTest(name = "\"{0}\" -> {1}")
		@CsvSource({
				"Buy NDQAB,NDQAB",
				"IVVAB bought,IVVAB",
				"Buy AAPL,AAPL",
				"IOOZ bought,IOOZ",
				"Buy VAS,VAS",
				"VGS bought,VGS",
		})
		void guessesCodeFromDescription(String description, String expected) {
			assertEquals(expected, withCode("Assets:Shares", description, "").code());
		}

		@Test
		void prefersLongestCodeAtEndOfDescription() {
			assertEquals("ABCDE", withCode("Assets:Shares", "XYZ ABCDE", "").code());
		}

		@Test
		void prefersTrailingCodeOverLeadingCodeOfSameLength() {
			assertEquals("BHP", withCode("Assets:Shares", "VAS swapped for BHP", "").code());
		}

		@Test
		void returnsEmptyWhenNoCodeCanBeGuessed() {
			assertEquals("", withCode("Assets:Shares", "Dividend reinvested", "").code());
		}
	}

	@Nested
	class DateComparisons {

		private final Movement movement = onDate(DATE);

		@Test
		void isBetweenIncludesStartAndEndDates() {
			assertTrue(movement.isBetween(DATE, DATE.plusDays(10)));
			assertTrue(movement.isBetween(DATE.minusDays(10), DATE));
			assertTrue(movement.isBetween(DATE, DATE));
		}

		@Test
		void isBetweenExcludesDatesOutsideRange() {
			assertFalse(movement.isBetween(DATE.plusDays(1), DATE.plusDays(10)));
			assertFalse(movement.isBetween(DATE.minusDays(10), DATE.minusDays(1)));
		}

		@Test
		void isSameDate() {
			assertTrue(movement.isSameDate(DATE));
			assertFalse(movement.isSameDate(DATE.plusDays(1)));
		}

		@Test
		void isAfterIsStrict() {
			assertTrue(movement.isAfter(DATE.minusDays(1)));
			assertFalse(movement.isAfter(DATE));
			assertFalse(movement.isAfter(DATE.plusDays(1)));
		}

		@Test
		void isBeforeOrEqualIncludesSameDay() {
			assertTrue(movement.isBeforeOrEqual(DATE.plusDays(1)));
			assertTrue(movement.isBeforeOrEqual(DATE));
			assertFalse(movement.isBeforeOrEqual(DATE.minusDays(1)));
		}

		@Test
		void compareToOrdersByDate() {
			Movement earlier = onDate(DATE.minusDays(3));
			Movement later = onDate(DATE.plusDays(3));

			assertTrue(earlier.compareTo(movement) < 0);
			assertTrue(later.compareTo(movement) > 0);
			assertEquals(0, movement.compareTo(onDate(DATE)));

			List<Movement> movements = new ArrayList<>(List.of(later, movement, earlier));
			Collections.sort(movements);
			assertEquals(List.of(earlier, movement, later), movements);
		}
	}

	@Nested
	class Superannuation {

		@Test
		void isSuperContributionMatchesNoteIgnoringCase() {
			assertTrue(withNote(AccountConstants.SUPER_CONTRIBUTION_NOTE).isSuperContribution());
			assertTrue(withNote(AccountConstants.SUPER_CONTRIBUTION_NOTE.toLowerCase()).isSuperContribution());
		}

		@Test
		void isSuperContributionIsFalseForOtherOrMissingNotes() {
			assertFalse(withNote("Salary").isSuperContribution());
			assertFalse(withNote(null).isSuperContribution());
		}

		@Test
		void isSuperOpeningBalanceMatchesPrefixIgnoringCase() {
			assertTrue(fromAccount(AccountConstants.EQUITY_SUPER_OPENING_BALANCE, "1000").isSuperOpeningBalance());
			assertTrue(fromAccount(AccountConstants.EQUITY_SUPER_OPENING_BALANCE.toUpperCase() + ":Hostplus", "1000")
					.isSuperOpeningBalance());
			assertFalse(fromAccount("Equity:Opening Balances:Bank", "1000").isSuperOpeningBalance());
		}

		@Test
		void classifiesSuperIncomeAndExpenseAccounts() {
			assertTrue(fromAccount(AccountConstants.SUPER_RETURNS, "50").isSuperEarnings());
			assertTrue(fromAccount(AccountConstants.SUPER_LOSSES, "-50").isSuperLosses());
			assertTrue(fromAccount(AccountConstants.SUPER_TAXES, "-50").isSuperTaxes());
			assertTrue(fromAccount(AccountConstants.SUPER_FEES, "-50").isSuperFees());
			assertTrue(fromAccount(AccountConstants.SUPER_INSURANCE, "-50").isSuperInsurance());
		}

		@Test
		void superAccountClassificationIgnoresCase() {
			assertTrue(fromAccount(AccountConstants.SUPER_FEES.toUpperCase(), "-50").isSuperFees());
			assertTrue(fromAccount(AccountConstants.SUPER_RETURNS.toLowerCase(), "50").isSuperEarnings());
		}

		@Test
		void superAccountClassificationRequiresExactAccount() {
			Movement subAccount = fromAccount(AccountConstants.SUPER_FEES + ":Admin", "-50");
			assertFalse(subAccount.isSuperFees());
		}

		@Test
		void isSuperTransferInRequiresSuperAccountAndPositiveAmount() {
			String account = AccountConstants.SUPER_ACCOUNTS + ":Hostplus";
			assertTrue(fromAccount(account, "500").isSuperTransferIn());
			assertFalse(fromAccount(account, "-500").isSuperTransferIn());
			assertFalse(fromAccount(account, "0").isSuperTransferIn());
			assertFalse(fromAccount("Assets:Bank", "500").isSuperTransferIn());
		}

		@Test
		void isSuperTransferOutForUnclassifiedNegativeAmounts() {
			assertTrue(fromAccount(AccountConstants.SUPER_ACCOUNTS + ":Hostplus", "-500").isSuperTransferOut());
			assertTrue(fromAccount("Assets:Bank", "-500").isSuperTransferOut());
		}

		@Test
		void isSuperTransferOutIsFalseForPositiveOrZeroAmounts() {
			assertFalse(fromAccount("Assets:Bank", "500").isSuperTransferOut());
			assertFalse(fromAccount("Assets:Bank", "0").isSuperTransferOut());
		}

		@Test
		void isSuperTransferOutExcludesFeesLossesInsuranceAndTaxes() {
			assertFalse(fromAccount(AccountConstants.SUPER_FEES, "-50").isSuperTransferOut());
			assertFalse(fromAccount(AccountConstants.SUPER_LOSSES, "-50").isSuperTransferOut());
			assertFalse(fromAccount(AccountConstants.SUPER_INSURANCE, "-50").isSuperTransferOut());
			assertFalse(fromAccount(AccountConstants.SUPER_TAXES, "-50").isSuperTransferOut());
		}
	}
}
