package com.hz.mymoney.data.utilities;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.ledger.Entry;
import com.hz.mymoney.data.models.ledger.FundPosting;
import com.hz.mymoney.data.models.ledger.IPosting;
import com.hz.mymoney.data.models.ledger.Ledger;
import com.hz.mymoney.data.models.ledger.LedgerEntry;
import com.hz.mymoney.data.models.ledger.PriceEntry;
import com.hz.mymoney.data.models.ledger.RawEntry;
import com.hz.mymoney.data.models.ledger.RawPosting;
import com.hz.mymoney.data.models.ledger.SharePosting;
import com.hz.mymoney.data.utilities.LedgerParser.LedgerEntryState;
import com.hz.mymoney.exceptions.FileLoadFailedException;
import com.hz.mymoney.exceptions.UnexpectedDataException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LedgerParserLoadingTests {

	private static final LedgerEntry OPEN_ENTRY = new LedgerEntry(LocalDate.of(2024, 1, 1), null, "T", null, new ArrayList<>());

	@Nested
	class ScanLine {

		@ParameterizedTest
		@ValueSource(strings = {"", "; note", "# note", "* heading", "% note", "| note"})
		void blankAndCommentLinesAreCommentEntries(String line) {
			assertEquals(LedgerEntryState.COMMENT_ENTRY, new LedgerParser().scanLine(line, null));
		}

		@Test
		void spacesOnlyLineOutsideAnEntryIsACommentEntry() {
			assertEquals(LedgerEntryState.COMMENT_ENTRY, new LedgerParser().scanLine("    ", null));
		}

		@Test
		void spacesOnlyLineInsideAnEntryEndsTheEntry() {
			assertEquals(LedgerEntryState.COMMENT_ENTRY, new LedgerParser().scanLine("    ", OPEN_ENTRY));
		}

		@ParameterizedTest
		@ValueSource(strings = {"P 2024/01/01 ABC $1.00", "P 2024-1-5 ABC 2.00 USD"})
		void priceLinesArePriceEntries(String line) {
			assertEquals(LedgerEntryState.PRICE_ENTRY, new LedgerParser().scanLine(line, null));
		}

		@ParameterizedTest
		@ValueSource(strings = {"account Assets:Cash", "include other.ledger", "year 2024", "commodity $",
				"i 2024/01/01 08:00:00 Work", "2024-01-01 open Assets:Cash", "2024-12-31 close Assets:Cash"})
		void directivesAreUnknown(String line) {
			assertEquals(LedgerEntryState.UNKNOWN, new LedgerParser().scanLine(line, null));
		}

		@ParameterizedTest
		@ValueSource(strings = {"2024/01/01 Groceries", "2024-01-01 Groceries", "2024/1/5 * Groceries", "2024/01/01 Opening Balance"})
		void dateAtStartBeginsAnEntry(String line) {
			assertEquals(LedgerEntryState.LEDGER_START_ENTRY, new LedgerParser().scanLine(line, null));
		}

		@Test
		void lowercaseDescriptionStartingWithOpenOrCloseBeginsAnEntry() {
			LedgerParser parser = new LedgerParser();
			assertEquals(LedgerEntryState.LEDGER_START_ENTRY, parser.scanLine("2024/01/01 opening balance", null));
			assertEquals(LedgerEntryState.LEDGER_START_ENTRY, parser.scanLine("2024/01/01 closeout sale", null));
			assertEquals(LedgerEntryState.LEDGER_START_ENTRY, parser.scanLine("2024/01/01 open day at the market", null));
		}

		@ParameterizedTest
		@ValueSource(strings = {"2024-01-01 open Assets:Cash", "2024-01-01 close Assets:Cash", "2024-01-01 open Assets:Shares:VAS AUD", "2026/10/10 open assets:cash:bank account"})
		void beancountOpenAndCloseAreDirectives(String line) {
			assertEquals(LedgerEntryState.UNKNOWN, new LedgerParser().scanLine(line, null));
		}

		@ParameterizedTest
		@ValueSource(strings = {"2024/01/01", "2024/01/01\tGroceries"})
		void dateWithoutADescriptionOrWithATabBeginsAnEntry(String line) {
			assertEquals(LedgerEntryState.LEDGER_START_ENTRY, new LedgerParser().scanLine(line, null));
		}

		@ParameterizedTest
		@ValueSource(strings = {"2024/01/01x", "Groceries", "24/01/01 Groceries", "P ABC $1.00"})
		void otherLinesAreUnknown(String line) {
			assertEquals(LedgerEntryState.UNKNOWN, new LedgerParser().scanLine(line, null));
		}

		@Test
		void indentedLineWithoutAnOpenEntryIsUnknown() {
			assertEquals(LedgerEntryState.UNKNOWN, new LedgerParser().scanLine("  Assets:Cash  $10", null));
		}

		@Test
		void singleSpaceIndentIsAPosting() {
			assertEquals(LedgerEntryState.CASH_POSTING, new LedgerParser().scanLine(" Assets:Cash  $10", OPEN_ENTRY));
		}

		@Test
		void indentedLinesInsideAnEntryAreClassifiedByContent() {
			LedgerParser parser = new LedgerParser();
			assertEquals(LedgerEntryState.COMMENT_POSTING, parser.scanLine("  ; memo", OPEN_ENTRY));
			assertEquals(LedgerEntryState.SHARE_POSTING, parser.scanLine("  Assets:Shares  10 ABC @ $1", OPEN_ENTRY));
			assertEquals(LedgerEntryState.FUND_POSTING, parser.scanLine("  Assets:Fund:Growth  $10", OPEN_ENTRY));
			assertEquals(LedgerEntryState.REMAINDER_POSTING, parser.scanLine("  Assets:Cash", OPEN_ENTRY));
			assertEquals(LedgerEntryState.CASH_POSTING, parser.scanLine("\tAssets:Cash\t$10", OPEN_ENTRY));
			assertEquals(LedgerEntryState.SHARE_POSTING, parser.scanLine("  Assets:Shares  10  ABC", OPEN_ENTRY));
			assertEquals(LedgerEntryState.SHARE_RESET_POSTING, parser.scanLine("  Assets:Shares  =  200  ABC", OPEN_ENTRY));
			assertEquals(LedgerEntryState.UNKNOWN, parser.scanLine("  A  B  C  D  E", OPEN_ENTRY));
		}

		@Test
		void shareMarkerWinsOverFundAccount() {
			assertEquals(LedgerEntryState.SHARE_POSTING, new LedgerParser().scanLine("  Assets:Fund:Growth  10 ABC @ $1", OPEN_ENTRY));
		}

		@Test
		void notesAreIgnoredWhenClassifyingPostings() {
			LedgerParser parser = new LedgerParser();
			assertEquals(LedgerEntryState.CASH_POSTING, parser.scanLine("  Assets:Cash  $10  ; paid @ shop", OPEN_ENTRY));
			assertEquals(LedgerEntryState.REMAINDER_POSTING, parser.scanLine("  Assets:Cash  ; a  b  c", OPEN_ENTRY));
		}

		@Test
		void blockCommentSwallowsLinesUntilEndComment() {
			LedgerParser parser = new LedgerParser();
			assertEquals(LedgerEntryState.BLOCK_COMMENT_START, parser.scanLine("Comment", null));
			assertEquals(LedgerEntryState.BLOCK_COMMENT_START, parser.scanLine("2024/01/01 Hidden", null));
			assertEquals(LedgerEntryState.BLOCK_COMMENT_START, parser.scanLine("  Assets:Cash  $10", OPEN_ENTRY));
			assertEquals(LedgerEntryState.BLOCK_COMMENT_END, parser.scanLine("END COMMENT", null));
			assertEquals(LedgerEntryState.LEDGER_START_ENTRY, parser.scanLine("2024/01/01 Visible", null));
		}

		@Test
		void endCommentOutsideABlockIsADirective() {
			assertEquals(LedgerEntryState.UNKNOWN, new LedgerParser().scanLine("end comment", null));
		}
	}

	@Nested
	class NewLedgerEntry {

		@Test
		void readsDateStatusDescriptionAndNote() {
			LedgerEntry e = new LedgerParser().newLedgerEntry("2024/01/15 * Groceries ; weekly shop");
			assertEquals(LocalDate.of(2024, 1, 15), e.getDate());
			assertEquals("*", e.getStatus());
			assertEquals("Groceries", e.getDescription());
			assertEquals("weekly shop", e.getNote());
			assertTrue(e.getPostings().isEmpty());
		}

		@Test
		void pendingStatusWithoutASpace() {
			LedgerEntry e = new LedgerParser().newLedgerEntry("2024-01-15 !Groceries");
			assertEquals("!", e.getStatus());
			assertEquals("Groceries", e.getDescription());
		}

		@Test
		void noStatusOrNote() {
			LedgerEntry e = new LedgerParser().newLedgerEntry("2024/01/15   Groceries   ");
			assertNull(e.getStatus());
			assertEquals("Groceries", e.getDescription());
			assertNull(e.getNote());
		}

		@Test
		void noteKeepsLaterSemicolons() {
			LedgerEntry e = new LedgerParser().newLedgerEntry("2024/01/15 Groceries ; a ; b");
			assertEquals("Groceries", e.getDescription());
			assertEquals("a ; b", e.getNote());
		}

		@Test
		void statusInTheMiddleIsPartOfTheDescription() {
			LedgerEntry e = new LedgerParser().newLedgerEntry("2024/01/15 Groceries *");
			assertNull(e.getStatus());
			assertEquals("Groceries *", e.getDescription());
		}

		@Test
		void badDateThrows() {
			assertThrows(UnexpectedDataException.class, () -> new LedgerParser().newLedgerEntry("2024/13/45 Groceries"));
		}

		@Test
		void headerWithoutADescriptionHasAnEmptyDescription() {
			LedgerEntry e = new LedgerParser().newLedgerEntry("2024/01/15");
			assertEquals(LocalDate.of(2024, 1, 15), e.getDate());
			assertEquals("", e.getDescription());
			assertNull(e.getNote());
		}

		@Test
		void tabAfterTheDateIsASeparator() {
			LedgerEntry e = new LedgerParser().newLedgerEntry("2024/01/15\t* Groceries  ; weekly");
			assertEquals(LocalDate.of(2024, 1, 15), e.getDate());
			assertEquals("Groceries", e.getDescription());
			assertEquals("weekly", e.getNote());
		}
	}

	@Nested
	class Postings {

		@Test
		void cashPostingReadsAccountAmountAndNote() {
			IPosting p = new LedgerParser().parseCashPosting("  Assets:Cash  $1,234.56  ; pay day");
			assertEquals("Assets:Cash", p.getAccount());
			assertMoney("1234.56", "", "$", p.getAmount());
			assertEquals("pay day", p.getNote());
			assertFalse(p.isSplit());
		}

		@Test
		void cashPostingWithCurrencyCode() {
			IPosting p = new LedgerParser().parseCashPosting("  Income:Salary  -10.00 USD");
			assertMoney("-10.00", "USD", "", p.getAmount());
			assertNull(p.getNote());
		}

		@Test
		void cashPostingWithASeparatedDollarSignKeepsTheSymbol() {
			IPosting p = new LedgerParser().parseCashPosting("  Assets:Cash  $  10");
			assertMoney("10.00", "", "$", p.getAmount());
		}

		@Test
		void cashPostingWithASeparatedEuroSignKeepsTheSymbol() {
			IPosting p = new LedgerParser().parseCashPosting("  Assets:Cash  €  -5.50");
			assertMoney("-5.50", "", "€", p.getAmount());
		}

		@Test
		void cashPostingWithBadAmountThrows() {
			assertThrows(UnexpectedDataException.class, () -> new LedgerParser().parseCashPosting("  Assets:Cash  ten"));
		}

		@Test
		void remainderPostingUsesTheGivenAmount() {
			IPosting p = new LedgerParser().parseRemainderPosting("  Assets:Cash  ; balance", new Money(new BigDecimal("-15.50"), "", "$"));
			assertEquals("Assets:Cash", p.getAccount());
			assertMoney("-15.50", "", "$", p.getAmount());
			assertEquals("balance", p.getNote());
		}

		@Test
		void fundPostingTakesItsCodeFromTheAccount() {
			IPosting p = new LedgerParser().parseFundPosting("  Assets:Fund:Growth  $100  ; top up");
			assertInstanceOf(FundPosting.class, p);
			assertEquals("Assets:Fund:Growth", p.getAccount());
			assertEquals("Growth", p.getCode());
			assertMoney("100", "", "$", p.getAmount());
			assertEquals("top up", p.getNote());
		}

		@Test
		void shareResetPostingIsASplit() {
			IPosting p = new LedgerParser().parseShareResetPosting("  Assets:Shares:ABC  =  200  ABC  ; 2 for 1");
			assertInstanceOf(SharePosting.class, p);
			assertTrue(p.isSplit());
			assertEquals("ABC", p.getCode());
			assertEquals(0, new BigDecimal("200").compareTo(p.getAmount().amount()));
			assertTrue(p.getPrice().isZero());
			assertEquals("2 for 1", p.getNote());
			assertEquals("  Assets:Shares:ABC  =  200  ABC  ;2 for 1", p.toString());
		}

		@Test
		void sharePostingWithoutAPriceHasAZeroPrice() {
			IPosting p = new LedgerParser().parseSharePosting("  Assets:Shares  10  ABC");
			assertEquals("ABC", p.getCode());
			assertEquals(0, BigDecimal.TEN.compareTo(p.getAmount().amount()));
			assertTrue(p.getPrice().isZero());
			assertTrue(p.getValue().isZero());
			assertFalse(p.isSplit());
		}

		@Test
		void sharePostingWithANote() {
			IPosting p = new LedgerParser().parseSharePosting("  Assets:Shares  10  ABC @ $2.50  ; bought");
			assertMoney("2.50", "", "$", p.getPrice());
			assertMoney("25.00", "", "$", p.getValue());
			assertEquals("bought", p.getNote());
		}

		@Test
		void totalCostWithCurrencyCodeGivesThePricePerShare() {
			IPosting p = new LedgerParser().parseSharePosting("  Assets:Shares  10  ABC @@ $100.00 USD");
			assertEquals(0, BigDecimal.TEN.compareTo(p.getPrice().amount()));
			assertEquals("USD", p.getPrice().currency());
			assertMoney("100.00", "USD", "$", p.getValue());
		}

		@Test
		void malformedTotalCostIsStillRead() {
			IPosting p = new LedgerParser().parseSharePosting("  Assets:Shares  10 ABC @@ $100");
			assertEquals("ABC", p.getCode());
			assertEquals(0, BigDecimal.TEN.compareTo(p.getPrice().amount()));
			assertMoney("100.00", "", "$", p.getValue());
		}

		@Test
		void malformedPriceWithASeparatedDollarSignKeepsTheSymbol() {
			IPosting p = new LedgerParser().parseSharePosting("  Assets:Shares  100 COL @ $ 12.00");
			assertEquals("COL", p.getCode());
			assertMoney("12.00", "", "$", p.getPrice());
		}

		@Test
		void sharePostingWithBadQuantityThrows() {
			assertThrows(NumberFormatException.class, () -> new LedgerParser().parseSharePosting("  Assets:Shares  ten  ABC @ $1"));
		}
	}

	@Nested
	class LoadLedger {

		@Test
		void keepsEveryLineInOrder() {
			Ledger ledger = parse("""
					; header
					account Assets:Cash

					2024/01/01 Pay
					  Assets:Cash  $10
					  Income:Salary
					P 2024/01/02 ABC $1.50
					2024/01/03 Spend
					  Expenses:Food  $4
					  Assets:Cash
					""");
			List<Entry> entries = ledger.getEntries();
			assertEquals(6, entries.size());
			assertEquals(new RawEntry("; header"), entries.get(0));
			assertEquals(new RawEntry("account Assets:Cash"), entries.get(1));
			assertEquals(new RawEntry(""), entries.get(2));
			assertEquals("Pay", ((LedgerEntry) entries.get(3)).getDescription());
			assertEquals(new PriceEntry("P 2024/01/02 ABC $1.50"), entries.get(4));
			assertEquals("Spend", ((LedgerEntry) entries.get(5)).getDescription());
			assertEquals(0, ledger.getLoadErrorCount());
			assertFalse(ledger.isReadOnly());
		}

		@Test
		void lastEntryIsKeptWithoutATrailingNewline() {
			Ledger ledger = parse("2024/01/01 Pay\n  Assets:Cash  $10\n  Income:Salary");
			assertEquals(1, ledger.getOnlyLedgerEntries().size());
		}

		@Test
		void commentPostingsAreKeptButNotCountedForBalance() {
			LedgerEntry e = single("""
					2024/01/01 Pay
					  ; memo
					  Assets:Cash  $10
					  Income:Salary  $-10
					""");
			assertEquals(3, e.getPostings().size());
			assertEquals(new RawPosting("  ; memo"), e.getPostings().getFirst());
			assertEquals(2, e.getNonRawPostings().size());
		}

		@Test
		void remainderPostingBalancesAllEarlierPostings() {
			LedgerEntry e = single("""
					2024/01/01 Spend
					  Expenses:Food  $10
					  Expenses:Fuel  $5.50
					  Assets:Cash
					""");
			assertMoney("-15.50", "", "$", e.getLastPosting().getAmount());
		}

		@Test
		void mixedPostingTypesAreParsed() {
			LedgerEntry e = single("""
					2024/01/01 Buy
					  Assets:Shares:ABC  10  ABC @ $2.00
					  Assets:Fund:Growth  $5
					  Assets:Cash
					""");
			assertInstanceOf(SharePosting.class, e.getPostings().get(0));
			assertInstanceOf(FundPosting.class, e.getPostings().get(1));
			assertMoney("-25.00", "", "$", e.getLastPosting().getAmount());
		}

		@Test
		void unbalancedEntryIsDroppedAndCountedAsAnError() {
			Ledger ledger = parse("""
					2024/01/01 Bad
					  Assets:Cash  $10
					  Income:Salary  $-5
					2024/01/02 Good
					  Assets:Cash  $1
					  Income:Salary
					""");
			assertEquals(List.of("Good"), ledger.getOnlyLedgerEntries().stream().map(LedgerEntry::getDescription).toList());
			assertEquals(1, ledger.getLoadErrorCount());
			assertTrue(ledger.isReadOnly());
		}

		@Test
		void entriesWithFewerThanTwoPostingsAreDropped() {
			Ledger ledger = parse("""
					2024/01/01 Header only
					2024/01/02 One posting
					  Assets:Cash  $0
					""");
			assertTrue(ledger.getOnlyLedgerEntries().isEmpty());
			assertEquals(2, ledger.getLoadErrorCount());
		}

		@Test
		void singleSpaceIndentedPostingsBelongToTheEntry() {
			LedgerEntry e = single("""
					2024/01/01 Pay
					 Assets:Cash  $10
					 Income:Salary
					""");
			assertEquals(2, e.getPostings().size());
			assertMoney("-10.00", "", "$", e.getPostings().get(1).getAmount());
		}

		@Test
		void postingsWithoutAHeaderAreKeptAsRawLines() {
			Ledger ledger = parse("  Assets:Cash  $10\n  Income:Salary\n");
			assertEquals(List.of(new RawEntry("  Assets:Cash  $10"), new RawEntry("  Income:Salary")), ledger.getEntries());
			assertEquals(0, ledger.getLoadErrorCount());
		}

		@Test
		void lowercaseOpenDescriptionIsAnEntry() {
			Ledger ledger = parse("""
					2024/01/01 opening balance
					  Assets:Cash  $10
					  Equity:Opening
					""");
			assertEquals(List.of("opening balance"), ledger.getOnlyLedgerEntries().stream().map(LedgerEntry::getDescription).toList());
			assertEquals(1, ledger.getEntries().size());
			assertEquals(0, ledger.getLoadErrorCount());
		}

		@Test
		void beancountOpenDirectiveIsKeptAsARawLine() {
			Ledger ledger = parse("2024-01-01 open Assets:Cash\n");
			assertEquals(List.of(new RawEntry("2024-01-01 open Assets:Cash")), ledger.getEntries());
		}

		@Test
		void headerWithoutADescriptionIsLoaded() {
			LedgerEntry e = single("2024/01/01\n  Assets:Cash  $1\n  Income:Salary\n");
			assertEquals("", e.getDescription());
		}

		@Test
		void blockCommentLinesAreKeptAsRawLines() {
			Ledger ledger = parse("""
					2024/01/01 Before
					  Assets:Cash  $1
					  Income:Salary
					comment
					2024/01/02 Hidden
					  Assets:Cash  $1
					end comment
					2024/01/03 After
					  Assets:Cash  $1
					  Income:Salary
					""");
			assertEquals(List.of("Before", "After"), ledger.getOnlyLedgerEntries().stream().map(LedgerEntry::getDescription).toList());
			assertEquals(new RawEntry("2024/01/02 Hidden"), ledger.getEntries().get(2));
			assertEquals(6, ledger.getEntries().size());
		}

		@Test
		void unclosedBlockCommentHidesTheRestOfTheFile() {
			Ledger ledger = parse("""
					comment
					2024/01/01 Hidden
					  Assets:Cash  $1
					  Income:Salary
					""");
			assertTrue(ledger.getOnlyLedgerEntries().isEmpty());
			assertEquals(4, ledger.getEntries().size());
		}

		@Test
		void unclosedBlockCommentDoesNotCarryIntoTheNextLoadOnTheSameParser() {
			LedgerParser parser = new LedgerParser();
			parser.loadLedger(stream("comment\n"));
			Ledger next = parser.loadLedger(stream("2024/01/01 Pay\n  Assets:Cash  $1\n  Income:Salary\n"));
			assertEquals(1, next.getOnlyLedgerEntries().size());
		}

		@Test
		void badAmountSkipsOnlyItsEntry() {
			Ledger ledger = parse("""
					2024/01/01 Bad
					  Assets:Cash  ten
					  Income:Salary
					2024/01/02 Good
					  Assets:Cash  $1
					  Income:Salary
					""");
			assertEquals(List.of("Good"), ledger.getOnlyLedgerEntries().stream().map(LedgerEntry::getDescription).toList());
			assertEquals(1, ledger.getLoadErrorCount());
			assertTrue(ledger.isReadOnly());
			assertTrue(ledger.getEntries().contains(new RawEntry("  Assets:Cash  ten")));
			assertTrue(ledger.getEntries().contains(new RawEntry("  Income:Salary")));
		}

		@Test
		void badDateSkipsOnlyItsEntry() {
			Ledger ledger = parse("""
					2024/01/01 Before
					  Assets:Cash  $1
					  Income:Salary
					2024/13/45 Bad
					  Assets:Cash  $1
					  Income:Salary
					2024/01/03 After
					  Assets:Cash  $1
					  Income:Salary
					""");
			assertEquals(List.of("Before", "After"), ledger.getOnlyLedgerEntries().stream().map(LedgerEntry::getDescription).toList());
			assertEquals(1, ledger.getLoadErrorCount());
			assertEquals(new RawEntry("2024/13/45 Bad"), ledger.getEntries().get(1));
		}

		@Test
		void badShareQuantitySkipsOnlyItsEntry() {
			Ledger ledger = parse("""
					2024/01/01 Buy
					  Assets:Shares  ten  ABC @ $1
					  Assets:Cash
					2024/01/02 Good
					  Assets:Cash  $1
					  Income:Salary
					""");
			assertEquals(List.of("Good"), ledger.getOnlyLedgerEntries().stream().map(LedgerEntry::getDescription).toList());
			assertEquals(1, ledger.getLoadErrorCount());
		}

		@Test
		void streamLedgerIsNamedStream() {
			assertEquals("Stream", parse("").getLedgerFileName());
		}

		@Test
		void streamReadFailureThrowsFileLoadFailed() {
			InputStream broken = new InputStream() {
				@Override
				public int read() throws IOException {
					throw new IOException("disk gone");
				}
			};
			assertThrows(FileLoadFailedException.class, () -> new LedgerParser().loadLedger(broken));
		}

		@Test
		void fileLedgerRecordsItsNameAndTimestamp(@TempDir Path dir) throws IOException {
			Path file = dir.resolve("main.ledger");
			Files.writeString(file, "2024/01/01 Pay\n  Assets:Cash  $1\n  Income:Salary\n");
			Ledger ledger = new LedgerParser().loadLedger(file);
			assertEquals(file.toString(), ledger.getLedgerFileName());
			assertEquals(Files.getLastModifiedTime(file), ledger.getLedgerFileStamp());
			assertFalse(ledger.fileChanged(Files.getLastModifiedTime(file)));
			assertEquals(1, ledger.getOnlyLedgerEntries().size());
		}

		@Test
		void missingFileThrowsFileLoadFailed(@TempDir Path dir) {
			assertThrows(FileLoadFailedException.class, () -> new LedgerParser().loadLedger(dir.resolve("missing.ledger")));
		}
	}

	private static void assertMoney(String amount, String currency, String symbol, Money actual) {
		assertEquals(0, new BigDecimal(amount).compareTo(actual.amount()), () -> "expected " + amount + " but was " + actual.amount());
		assertEquals(currency, actual.currency());
		assertEquals(symbol, actual.currencySymbol());
	}

	private static InputStream stream(String text) {
		return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
	}

	private static Ledger parse(String text) {
		return new LedgerParser().loadLedger(stream(text));
	}

	private static LedgerEntry single(String text) {
		List<LedgerEntry> entries = parse(text).getOnlyLedgerEntries();
		assertEquals(1, entries.size());
		return entries.getFirst();
	}
}
