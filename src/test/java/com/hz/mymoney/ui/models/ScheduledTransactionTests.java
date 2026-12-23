package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduledTransactionTests {

	private static ScheduledTransaction due(LocalDate dueDate) {
		return new ScheduledTransaction("Rent", false, true, dueDate, new Money("100.00"), 1, "m", List.of());
	}

	private static ScheduledTransaction recurring(String amount, int recurrenceAmount, String recurrenceType) {
		return new ScheduledTransaction("Bill", false, true, LocalDate.of(2026, 1, 1), new Money(amount),
				recurrenceAmount, recurrenceType, List.of());
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, new Money(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
	}

	private static LocalDate today() {
		return LocalDate.now();
	}

	@Nested
	class DueDateFlags {

		private void assertFlags(ScheduledTransaction tx, boolean past, boolean today, boolean tomorrow, boolean soon, boolean notYetDue) {
			assertEquals(past, tx.isInPast(), "isInPast");
			assertEquals(today, tx.isDueToday(), "isDueToday");
			assertEquals(tomorrow, tx.isDueTomorrow(), "isDueTomorrow");
			assertEquals(soon, tx.isDueSoon(), "isDueSoon");
			assertEquals(notYetDue, tx.isNotYetDue(), "isNotYetDue");
		}

		@Test
		void longAgoIsOnlyInPast() {
			assertFlags(due(today().minusYears(1)), true, false, false, false, false);
		}

		@Test
		void yesterdayIsOnlyInPast() {
			assertFlags(due(today().minusDays(1)), true, false, false, false, false);
		}

		@Test
		void todayIsOnlyDueToday() {
			assertFlags(due(today()), false, true, false, false, false);
		}

		@Test
		void tomorrowIsOnlyDueTomorrow() {
			assertFlags(due(today().plusDays(1)), false, false, true, false, false);
		}

		@Test
		void inTwoDaysIsOnlyDueSoon() {
			assertFlags(due(today().plusDays(2)), false, false, false, true, false);
		}

		@Test
		void inThreeDaysIsOnlyNotYetDue() {
			assertFlags(due(today().plusDays(3)), false, false, false, false, true);
		}

		@Test
		void farFutureIsOnlyNotYetDue() {
			assertFlags(due(today().plusYears(1)), false, false, false, false, true);
		}

		@Test
		void everyDateHasExactlyOneFlag() {
			for (int offset = -5; offset <= 5; offset++) {
				ScheduledTransaction tx = due(today().plusDays(offset));
				int set = 0;
				for (boolean flag : new boolean[]{tx.isInPast(), tx.isDueToday(), tx.isDueTomorrow(), tx.isDueSoon(), tx.isNotYetDue()}) {
					if (flag) set++;
				}
				assertEquals(1, set, "offset " + offset);
			}
		}

		@Test
		void nullDueDateThrows() {
			assertThrows(NullPointerException.class, () -> due(null).isDueToday());
		}
	}

	@Nested
	class RecurrenceDescription {

		@ParameterizedTest
		@CsvSource({
				"1, d, Every Day",
				"1, w, Every Week",
				"1, m, Every Month",
				"1, y, Every Year",
				"2, w, Every 2 Weeks",
				"3, m, Every 3 Months",
				"10, d, Every 10 Days",
				"2, y, Every 2 Years",
				"1, M, Every Month",
				"4, W, Every 4 Weeks"
		})
		void describesRecurrence(int amount, String type, String expected) {
			assertEquals(expected, recurring("10.00", amount, type).recurrenceDescription());
		}

		@Test
		void zeroRecurrenceIsUnknown() {
			assertEquals("Every Unknown", recurring("10.00", 0, "m").recurrenceDescription());
		}

		@Test
		void negativeRecurrenceIsUnknown() {
			assertEquals("Every Unknown", recurring("10.00", -1, "m").recurrenceDescription());
		}

		@Test
		void unknownTypeThrows() {
			assertThrows(NoSuchElementException.class, () -> recurring("10.00", 1, "q").recurrenceDescription());
			assertThrows(NoSuchElementException.class, () -> recurring("10.00", 2, "q").recurrenceDescription());
		}
	}

	@Nested
	class TotalForYear {

		@ParameterizedTest
		@CsvSource({
				"10.00, 1, d, 3650.00",
				"10.00, 7, d, 520.00",
				"100.00, 1, w, 5200.00",
				"100.00, 2, w, 2600.00",
				"50.00, 1, m, 600.00",
				"50.00, 3, m, 200.00",
				"50.00, 12, m, 50.00",
				"1200.00, 1, y, 1200.00"
		})
		void multipliesByOccurrencesPerYear(String amount, int recurrenceAmount, String type, String expected) {
			assertMoney(expected, recurring(amount, recurrenceAmount, type).totalForYear());
		}

		@Test
		void keepsCurrencyOfAmount() {
			ScheduledTransaction tx = new ScheduledTransaction("Bill", false, true, LocalDate.of(2026, 1, 1),
					new Money("10.00", Money.EURO), 1, "m", List.of());
			Money total = tx.totalForYear();
			assertEquals(Money.EURO, total.currency());
			assertEquals(Money.EURO_SYMBOL, total.currencySymbol());
			assertMoney("120.00", total);
		}

		@Test
		void negativeAmountGivesNegativeTotal() {
			assertMoney("-120.00", recurring("-10.00", 1, "m").totalForYear());
		}

		@Test
		void zeroAmountGivesZero() {
			assertMoney("0", recurring("0.00", 1, "w").totalForYear());
		}

		@Test
		void occurrencesAreRoundedDown() {
			assertMoney("1210.00", recurring("10.00", 3, "d").totalForYear());
			assertMoney("100.00", recurring("10.00", 5, "w").totalForYear());
			assertMoney("20.00", recurring("10.00", 5, "m").totalForYear());
		}

		@Test
		void recurrenceLongerThanAYearGivesZero() {
			assertMoney("0", recurring("10.00", 13, "m").totalForYear());
			assertMoney("0", recurring("10.00", 2, "y").totalForYear());
			assertMoney("0", recurring("10.00", 400, "d").totalForYear());
		}

		@Test
		void uppercaseTypesAreTreatedTheSameAsLower() {
			assertMoney("120.00", recurring("10.00", 1, "m").totalForYear());
			assertMoney("520.00", recurring("10.00", 1, "w").totalForYear());
			assertMoney("3650.00", recurring("10.00", 1, "d").totalForYear());
			assertMoney("120.00", recurring("10.00", 1, "M").totalForYear());
			assertMoney("520.00", recurring("10.00", 1, "W").totalForYear());
			assertMoney("3650.00", recurring("10.00", 1, "D").totalForYear());
		}

		@Test
		void unknownTypeIsTreatedAsYearly() {
			assertMoney("10.00", recurring("10.00", 1, "q").totalForYear());
		}

		@Test
		void zeroRecurrenceGivesZero() {
			assertMoney("0", recurring("10.00", 0, "m").totalForYear());
		}

		@Test
		void negativeRecurrenceGivesZeroTotal() {
			assertMoney("0", recurring("10.00", -1, "m").totalForYear());
		}

		@Test
		void nullTypeThrows() {
			assertThrows(NullPointerException.class, () -> recurring("10.00", 1, null).totalForYear());
		}
	}

	@Nested
	class Ordering {

		@Test
		void comparesByDueDate() {
			ScheduledTransaction earlier = due(LocalDate.of(2026, 1, 1));
			ScheduledTransaction later = due(LocalDate.of(2026, 1, 2));
			assertTrue(earlier.compareTo(later) < 0);
			assertTrue(later.compareTo(earlier) > 0);
			assertEquals(0, earlier.compareTo(due(LocalDate.of(2026, 1, 1))));
		}

		@Test
		void sortsByDueDate() {
			ScheduledTransaction a = due(LocalDate.of(2026, 3, 1));
			ScheduledTransaction b = due(LocalDate.of(2026, 1, 1));
			ScheduledTransaction c = due(LocalDate.of(2026, 2, 1));
			List<ScheduledTransaction> list = new ArrayList<>(List.of(a, b, c));
			list.sort(null);
			assertEquals(List.of(b, c, a), list);
		}

		@Test
		void sameDateComparesEqualButIsNotEqual() {
			LocalDate date = LocalDate.of(2026, 1, 1);
			ScheduledTransaction rent = new ScheduledTransaction("Rent", false, true, date, new Money("100.00"), 1, "m", List.of());
			ScheduledTransaction salary = new ScheduledTransaction("Salary", true, false, date, new Money("500.00"), 2, "w", List.of());
			assertEquals(0, rent.compareTo(salary));
			assertNotEquals(rent, salary);
		}
	}

	@Nested
	class RecordFields {

		@Test
		void exposesComponents() {
			List<Journal> journals = List.of(new Journal("Rent", "Expenses:Rent", new Money("100.00")));
			ScheduledTransaction tx = new ScheduledTransaction("Rent", true, false, LocalDate.of(2026, 5, 1),
					new Money("100.00"), 2, "w", journals);
			assertEquals("Rent", tx.description());
			assertTrue(tx.isIncoming());
			assertFalse(tx.isOutgoing());
			assertEquals(LocalDate.of(2026, 5, 1), tx.dueDate());
			assertMoney("100.00", tx.amount());
			assertEquals(2, tx.recurrenceAmount());
			assertEquals("w", tx.recurrenceType());
			assertEquals(journals, tx.journals());
		}

		@Test
		void canBeBothIncomingAndOutgoing() {
			ScheduledTransaction tx = new ScheduledTransaction("Transfer", true, true, LocalDate.of(2026, 5, 1),
					new Money("100.00"), 1, "m", List.of());
			assertTrue(tx.isIncoming());
			assertTrue(tx.isOutgoing());
		}

		@Test
		void equalWhenAllFieldsMatch() {
			assertEquals(due(LocalDate.of(2026, 1, 1)), due(LocalDate.of(2026, 1, 1)));
			assertEquals(due(LocalDate.of(2026, 1, 1)).hashCode(), due(LocalDate.of(2026, 1, 1)).hashCode());
		}
	}
}
