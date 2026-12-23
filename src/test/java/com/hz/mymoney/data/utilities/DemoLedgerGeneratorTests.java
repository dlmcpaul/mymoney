package com.hz.mymoney.data.utilities;

import com.hz.mymoney.data.models.ledger.Ledger;
import com.hz.mymoney.data.models.ledger.LedgerEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DemoLedgerGeneratorTests {

	private static final LocalDate END = LocalDate.of(2026, 12, 23);
	private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-23T00:00:00Z"), ZoneOffset.UTC);

	private static DemoLedgerGenerator generator(long seed) {
		return new DemoLedgerGenerator(new Random(seed), FIXED_CLOCK);
	}

	@ParameterizedTest
	@ValueSource(longs = {1, 2, 3, 42, 1234, 99999})
	void generatesLedgerThatLoadsWithoutErrorsAndBalances(long seed) {
		Ledger ledger = generator(seed).generate();

		assertEquals(0, ledger.getLoadErrorCount());
		assertFalse(ledger.isReadOnly());
		List<LedgerEntry> entries = ledger.getOnlyLedgerEntries();
		assertTrue(entries.size() > 100, "entries " + entries.size());
		entries.forEach(e -> assertTrue(e.isBalanced(), () -> "unbalanced " + e));
		assertEquals(entries.size(), ledger.getEntries().size(), "every generated line should parse as an entry");
	}

	@Test
	void coversTheTwentyFourMonthsUpToToday() {
		List<LedgerEntry> entries = generator(7).generate().getOnlyLedgerEntries();

		assertEquals(LocalDate.of(2024, 12, 1), entries.getFirst().getDate());
		assertTrue(entries.stream().noneMatch(e -> e.getDate().isAfter(END)));
		assertTrue(entries.stream().anyMatch(e -> e.getDate().isAfter(END.minusDays(14))));
	}

	@Test
	void entriesAreInDateOrder() {
		List<LedgerEntry> entries = generator(8).generate().getOnlyLedgerEntries();

		for (int i = 1; i < entries.size(); i++) {
			assertFalse(entries.get(i).getDate().isBefore(entries.get(i - 1).getDate()));
		}
	}

	@Test
	void sameSeedGivesSameLedger() {
		assertEquals(generator(5).generateText(END), generator(5).generateText(END));
	}

	@Test
	void differentSeedsGiveDifferentLedgers() {
		assertNotEquals(generator(5).generateText(END), generator(6).generateText(END));
	}

	@Test
	void includesTheKindsOfEntryTheDemoShows() {
		String text = generator(9).generateText(END);

		assertTrue(text.contains("Opening balance"));
		assertTrue(text.contains("Salary"));
		assertTrue(text.contains("ETF purchase"));
		assertTrue(text.contains("Assets:Shares:VDHG  "));
		assertTrue(text.contains("Dividends received VDHG"));
		assertTrue(text.contains("My Bank Visa Payment"));
		assertTrue(text.contains("Expenses:Food:Groceries"));
	}

	@Test
	void formatsMoneyLikeTheLedgerFiles() {
		assertEquals("$0.05", DemoLedgerGenerator.money(5));
		assertEquals("$1,234.50", DemoLedgerGenerator.money(123_450));
		assertEquals("-$100,000.00", DemoLedgerGenerator.money(-10_000_000));
	}
}