package com.hz.mymoney.ui.models.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RecurrenceTests {

	@ParameterizedTest
	@CsvSource({
			"d, Day",
			"w, Week",
			"m, Month",
			"y, Year",
			"D, Day",
			"W, Week",
			"M, Month",
			"Y, Year"
	})
	void countOfOneUsesSingularUnitWithoutNumber(String code, String expected) {
		assertEquals(expected, Recurrence.makeRecurrence(1, code));
	}

	@ParameterizedTest
	@CsvSource({
			"2, d, 2 Days",
			"3, w, 3 Weeks",
			"6, m, 6 Months",
			"10, y, 10 Years"
	})
	void otherCountsUsePluralUnitWithNumber(int count, String code, String expected) {
		assertEquals(expected, Recurrence.makeRecurrence(count, code));
	}

	@Test
	void zeroCountReturnsUnknown() {
		assertEquals("Unknown", Recurrence.makeRecurrence(0, "m"));
	}

	@Test
	void negativeCountReturnsUnknown() {
		assertEquals("Unknown", Recurrence.makeRecurrence(-1, "w"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"x", "", "months"})
	void unknownCodeThrowsForSingular(String code) {
		assertThrows(NoSuchElementException.class, () -> Recurrence.makeRecurrence(1, code));
	}

	@ParameterizedTest
	@ValueSource(strings = {"x", "", "months"})
	void unknownCodeThrowsForPlural(String code) {
		assertThrows(NoSuchElementException.class, () -> Recurrence.makeRecurrence(2, code));
	}

	@Test
	void nullCodeThrows() {
		assertThrows(NoSuchElementException.class, () -> Recurrence.makeRecurrence(1, null));
		assertThrows(NoSuchElementException.class, () -> Recurrence.makeRecurrence(2, null));
	}
}
