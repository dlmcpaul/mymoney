package com.hz.mymoney.ui.services;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.ledger.IPosting;
import com.hz.mymoney.data.models.ledger.Ledger;
import com.hz.mymoney.data.models.ledger.LedgerEntry;
import com.hz.mymoney.data.models.ledger.Posting;
import com.hz.mymoney.data.models.ledger.RawEntry;
import com.hz.mymoney.data.services.LedgerServices;
import com.hz.mymoney.ui.services.PrefillLogicService.JournalResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PrefillLogicServiceTests {

	private static final LocalDate RECENT = LocalDate.now().minusDays(10);

	private Ledger ledger;
	private PrefillLogicService service;

	@BeforeEach
	void setUp() {
		LedgerServices ledgerServices = mock(LedgerServices.class);
		ledger = new Ledger();
		when(ledgerServices.getLedger()).thenReturn(ledger);
		service = new PrefillLogicService(ledgerServices);
	}

	private void add(LocalDate date, String description, String debit, String credit) {
		List<IPosting> postings = List.of(
				new Posting(debit, new Money("-25.00")),
				new Posting(credit, new Money("25.00")));
		ledger.add(new LedgerEntry(date, description, postings));
	}

	private void addWithPostings(String description, String firstAmount, String secondAmount) {
		ledger.add(new LedgerEntry(RECENT, description, List.of(
				new Posting("Assets:Bank", new Money(firstAmount)),
				new Posting("Expenses:Groceries", new Money(secondAmount)))));
	}

	@Nested
	class SmartPreFillExact {

		@Test
		void returnsNegativeThenPositiveAccountForMatchingEntry() {
			add(RECENT, "Woolworths", "Assets:Bank", "Expenses:Groceries");

			assertEquals(List.of(new JournalResult("Woolworths", "Assets:Bank", "Expenses:Groceries")),
					service.smartPreFillExact("Woolworths"));
		}

		@Test
		void usesPostingSignsNotPostingOrder() {
			ledger.add(new LedgerEntry(RECENT, "Woolworths", List.of(
					new Posting("Expenses:Groceries", new Money("25.00")),
					new Posting("Assets:Bank", new Money("-25.00")))));

			assertEquals(List.of(new JournalResult("Woolworths", "Assets:Bank", "Expenses:Groceries")),
					service.smartPreFillExact("Woolworths"));
		}

		@Test
		void matchesIgnoringCaseButKeepsStoredDescription() {
			add(RECENT, "Woolworths", "Assets:Bank", "Expenses:Groceries");

			assertEquals(List.of(new JournalResult("Woolworths", "Assets:Bank", "Expenses:Groceries")),
					service.smartPreFillExact("wOOLWORTHS"));
		}

		@Test
		void doesNotMatchPrefixes() {
			add(RECENT, "Woolworths Metro", "Assets:Bank", "Expenses:Groceries");

			assertTrue(service.smartPreFillExact("Woolworths").isEmpty());
		}

		@Test
		void removesDuplicateResultsAndKeepsLedgerOrder() {
			add(RECENT, "Woolworths", "Assets:Bank", "Expenses:Groceries");
			add(RECENT.minusDays(7), "Woolworths", "Assets:Bank", "Expenses:Groceries");
			add(RECENT.minusDays(14), "Woolworths", "Liabilities:Card", "Expenses:Groceries");

			assertEquals(List.of(
							new JournalResult("Woolworths", "Assets:Bank", "Expenses:Groceries"),
							new JournalResult("Woolworths", "Liabilities:Card", "Expenses:Groceries")),
					service.smartPreFillExact("Woolworths"));
		}

		@Test
		void ignoresEntriesOneYearOldOrOlder() {
			add(LocalDate.now().minusYears(1), "Woolworths", "Assets:Bank", "Expenses:Groceries");
			add(LocalDate.now().minusYears(2), "Woolworths", "Assets:Bank", "Expenses:Groceries");
			add(LocalDate.now().minusYears(1).plusDays(1), "Woolworths", "Liabilities:Card", "Expenses:Groceries");

			assertEquals(List.of(new JournalResult("Woolworths", "Liabilities:Card", "Expenses:Groceries")),
					service.smartPreFillExact("Woolworths"));
		}

		@Test
		void ignoresEntriesThatAreNotLedgerEntries() {
			ledger.add(new RawEntry("; Woolworths"));
			add(RECENT, "Woolworths", "Assets:Bank", "Expenses:Groceries");

			assertEquals(1, service.smartPreFillExact("Woolworths").size());
		}

		@Test
		void returnsEmptyListForEmptyLedger() {
			assertTrue(service.smartPreFillExact("Woolworths").isEmpty());
		}

		@Test
		void throwsWhenMatchingEntryHasNoNegativePosting() {
			addWithPostings("Woolworths", "0.00", "25.00");

			assertThrows(NullPointerException.class, () -> service.smartPreFillExact("Woolworths"));
		}

		@Test
		void throwsWhenMatchingEntryHasNoPositivePosting() {
			addWithPostings("Woolworths", "-25.00", "0.00");

			assertThrows(NullPointerException.class, () -> service.smartPreFillExact("Woolworths"));
		}
	}

	@Nested
	class SmartPreFill {

		@Test
		void matchesDescriptionsStartingWithTheTextIgnoringCase() {
			add(RECENT, "Woolworths Metro", "Assets:Bank", "Expenses:Groceries");
			add(RECENT, "Woolworths", "Liabilities:Card", "Expenses:Groceries");
			add(RECENT, "Coles", "Assets:Bank", "Expenses:Groceries");

			assertEquals(List.of(
							new JournalResult("Woolworths Metro", "Assets:Bank", "Expenses:Groceries"),
							new JournalResult("Woolworths", "Liabilities:Card", "Expenses:Groceries")),
					service.smartPreFill("wool"));
		}

		@Test
		void doesNotMatchTextInTheMiddleOfADescription() {
			add(RECENT, "Big Woolworths", "Assets:Bank", "Expenses:Groceries");

			assertTrue(service.smartPreFill("Wool").isEmpty());
		}

		@Test
		void skipsDescriptionsShorterThanTheText() {
			add(RECENT, "Wool", "Assets:Bank", "Expenses:Groceries");

			assertTrue(service.smartPreFill("Woolworths").isEmpty());
		}

		@Test
		void emptyTextMatchesEveryRecentEntry() {
			add(RECENT, "Woolworths", "Assets:Bank", "Expenses:Groceries");
			add(RECENT, "Coles", "Assets:Bank", "Expenses:Groceries");
			add(LocalDate.now().minusYears(2), "Aldi", "Assets:Bank", "Expenses:Groceries");

			assertEquals(2, service.smartPreFill("").size());
		}

		@Test
		void removesDuplicateResults() {
			add(RECENT, "Woolworths", "Assets:Bank", "Expenses:Groceries");
			add(RECENT.minusDays(7), "Woolworths", "Assets:Bank", "Expenses:Groceries");

			assertEquals(1, service.smartPreFill("Wool").size());
		}

		@Test
		void ignoresEntriesOneYearOldOrOlder() {
			add(LocalDate.now().minusYears(1), "Woolworths", "Assets:Bank", "Expenses:Groceries");

			assertTrue(service.smartPreFill("Wool").isEmpty());
		}

		@Test
		void ignoresEntriesThatAreNotLedgerEntries() {
			ledger.add(new RawEntry("Woolworths"));

			assertTrue(service.smartPreFill("Wool").isEmpty());
		}

		@Test
		void throwsWhenMatchingEntryHasNoNegativePosting() {
			addWithPostings("Woolworths", "0.00", "25.00");

			assertThrows(NullPointerException.class, () -> service.smartPreFill("Wool"));
		}

		@Test
		void throwsWhenMatchingEntryHasNoPositivePosting() {
			addWithPostings("Woolworths", "-25.00", "0.00");

			assertThrows(NullPointerException.class, () -> service.smartPreFill("Wool"));
		}
	}

	@Nested
	class SmartShortcuts {

		@ParameterizedTest
		@CsvSource({
				"a, Assets:",
				"A, Assets:",
				"l, Liabilities:",
				"L, Liabilities:",
				"i, Income:",
				"I, Income:",
				"ex, Expenses:",
				"EX, Expenses:",
				"Ex, Expenses:",
				"eq, Equity:",
				"EQ, Equity:"
		})
		void expandsShortcutsIgnoringCase(String value, String expected) {
			assertEquals(expected, service.smartShortcuts(value));
		}

		@ParameterizedTest
		@ValueSource(strings = {"e", "x", "as", "in", "a:", " a", "Assets", "exp", "Expenses:Food"})
		void returnsOtherValuesUnchanged(String value) {
			assertEquals(value, service.smartShortcuts(value));
		}

		@Test
		void returnsEmptyValueUnchanged() {
			assertEquals("", service.smartShortcuts(""));
		}
	}

	@Nested
	class SmartLookahead {

		@Test
		void completesMiddleSectionWhenThreePartAccountsShareIt() {
			assertEquals("Expenses:Food:", service.smartLookahead("Expenses:Fo",
					List.of("Expenses:Food:Groceries", "Expenses:Food:Dining")));
		}

		@Test
		void completesLastSectionForASingleTwoPartAccount() {
			assertEquals("Assets:Bank", service.smartLookahead("Assets:B", List.of("Assets:Bank")));
		}

		@Test
		void keepsEverythingUpToTheLastColonOfTheValue() {
			assertEquals("Expenses:Food:Groceries", service.smartLookahead("Expenses:Food:Gr",
					List.of("Food:Groceries")));
		}

		@Test
		void replacesWholeValueWhenItHasNoColon() {
			assertEquals("Bank", service.smartLookahead("Ass", List.of("Assets:Bank")));
		}

		@Test
		void returnsValueWhenThreePartAccountsHaveDifferentMiddleSections() {
			assertEquals("Expenses:", service.smartLookahead("Expenses:",
					List.of("Expenses:Food:Groceries", "Expenses:Travel:Fuel")));
		}

		@Test
		void returnsValueWhenTwoPartAccountsDiffer() {
			assertEquals("Assets:", service.smartLookahead("Assets:", List.of("Assets:Bank", "Assets:Cash")));
		}

		@Test
		void returnsValueWhenThereAreNoAccounts() {
			assertEquals("Assets:", service.smartLookahead("Assets:", List.of()));
		}

		@Test
		void ignoresAccountsWithOneOrMoreThanThreeSections() {
			assertEquals("Expenses:Food:", service.smartLookahead("Expenses:F", List.of(
					"Expenses", "Expenses:Food:Groceries", "Expenses:Travel:Fuel:Car")));
		}

		@Test
		void returnsValueWhenEveryAccountIsIgnored() {
			assertEquals("Exp", service.smartLookahead("Exp", List.of("Expenses", "A:B:C:D")));
		}

		@Test
		void trimsSectionsAndSkipsEmptyOnes() {
			assertEquals("Assets:Bank", service.smartLookahead("Assets:B", List.of(" Assets :: Bank ")));
		}

		@Test
		void twoAndThreePartAccountsWithTheSameSectionDoNotCombine() {
			assertEquals("Expenses:F", service.smartLookahead("Expenses:F",
					List.of("Expenses:Food:Groceries", "Expenses:Food")));
		}
	}
}
