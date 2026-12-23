package com.hz.mymoney.data.services;

import com.hz.mymoney.configuration.AccountConstants;
import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.Account;
import com.hz.mymoney.data.models.coa.ChartOfAccounts;
import com.hz.mymoney.data.models.coa.Movement;
import com.hz.mymoney.data.models.ledger.IPosting;
import com.hz.mymoney.data.models.ledger.Ledger;
import com.hz.mymoney.data.models.ledger.LedgerEntry;
import com.hz.mymoney.data.models.ledger.Posting;
import com.hz.mymoney.data.utilities.DemoLedgerGenerator;
import com.hz.mymoney.exceptions.FileSaveFailedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class LedgerServicesTests {

	private static final String SALARY_ENTRY = """
			2024/01/10 Salary
			    Assets:Bank  $100.00
			    Income:Salary
			""";

	private static final String DEMO_PATH = LedgerServices.DEMO_LEDGER;
	private static final String TEST_FILE = "main.ledger";

	@TempDir
	Path dir;

	private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-23T00:00:00Z"), ZoneOffset.UTC);

	private LedgerServices services;

	@BeforeEach
	void setUp() {
		services = new LedgerServices(new DemoLedgerGenerator(new Random(42), FIXED_CLOCK));
	}

	private Path writeTestLedger(String content) throws IOException {
		Path file = dir.resolve(TEST_FILE);
		Files.writeString(file, content, StandardCharsets.UTF_8);
		return file;
	}

	private Path loadTestFile(String content) throws IOException {
		Path file = writeTestLedger(content);
		services.startUp(file.toString());
		services.reloadLedger();
		return file;
	}

	private static Account account(ChartOfAccounts coa, String name) {
		return coa.findAccount(name).orElseThrow(() -> new AssertionError("Missing account " + name));
	}

	private static Movement onlyMovement(ChartOfAccounts coa, String name) {
		Account account = account(coa, name);
		assertEquals(1, account.getMovements().size(), "movements for " + name);
		return account.getMovements().element();
	}

	private static void assertAmount(String expected, Money actual) {
		assertEquals(0, new BigDecimal(expected).compareTo(actual.amount()), () -> "expected " + expected + " but was " + actual);
	}

	@Nested
	class Reloading {

		@Test
		void doesNothingBeforeStartUp() throws IOException {
			services.reloadLedger();

			assertNull(services.getLedger());
			assertNull(services.getCoa());
		}

		@Test
		void loadsLedgerAndBuildsChartOfAccountsFromFile() throws IOException {
			loadTestFile(SALARY_ENTRY);

			assertEquals(1, services.getLedger().getOnlyLedgerEntries().size());
			assertFalse(services.getLedger().isReadOnly());

			ChartOfAccounts coa = services.getCoa();
			assertEquals(2, coa.totalAccounts());
			Movement bank = onlyMovement(coa, "Assets:Bank");
			assertEquals("Income:Salary", bank.sourceAccount());
			assertEquals("Salary", bank.description());
			assertAmount("100.00", bank.amount());
			Movement salary = onlyMovement(coa, "Income:Salary");
			assertEquals("Assets:Bank", salary.sourceAccount());
			assertAmount("-100.00", salary.amount());
		}

		@Test
		void ignoresPriceLinesAndCommentsWhenBuildingChartOfAccounts() throws IOException {
			loadTestFile("; opening comment\nP 2024/01/01 VDHG $70.00\n\n" + SALARY_ENTRY);

			assertEquals(1, services.getLedger().getOnlyLedgerEntries().size());
			assertEquals(1, services.getLedger().getOnlyPriceEntries().size());
			assertEquals(2, services.getCoa().totalAccounts());
		}

		@Test
		void chartOfAccountsIsDatedTomorrowButIncludesLaterEntries() throws IOException {
			LocalDate nextYear = LocalDate.now().plusYears(1);
			loadTestFile(nextYear.toString().replace('-', '/') + " Future\n    Assets:Bank  $5.00\n    Income:Other\n");

			assertEquals(LocalDate.now().plusDays(1), services.getCoa().getAsAt());
			assertTrue(services.getCoa().findAccount("Income:Other").isPresent());
		}

		@Test
		void picksUpChangesToTheFileOnReload() throws IOException {
			Path file = loadTestFile(SALARY_ENTRY);
			ChartOfAccounts first = services.getCoa();

			Files.writeString(file, SALARY_ENTRY + "\n2024/01/11 Bonus\n    Assets:Bank  $50.00\n    Income:Bonus\n");
			services.reloadLedger();

			assertEquals(2, services.getLedger().getOnlyLedgerEntries().size());
			assertNotSame(first, services.getCoa());
			assertEquals(2, account(services.getCoa(), "Assets:Bank").getMovements().size());
		}

		@Test
		void ledgerWithBadLinesLoadsAsReadOnly() throws IOException {
			loadTestFile(SALARY_ENTRY + "\n2024/01/11 Broken\n    Assets:Bank  $abc\n    Income:Other\n");

			Ledger ledger = services.getLedger();
			assertTrue(ledger.isReadOnly());
			assertTrue(ledger.getLoadErrorCount() > 0);
			assertEquals(1, ledger.getOnlyLedgerEntries().size());
			assertTrue(services.getCoa().findAccount("Income:Other").isEmpty());
		}

		@Test
		void missingFileThrowsFileNotFound() {
			services.startUp(dir.resolve("missing.ledger").toString());

			assertThrows(FileNotFoundException.class, services::reloadLedger);
			assertNull(services.getLedger());
			assertNull(services.getCoa());
		}

		@Test
		void missingFileOnReloadKeepsPreviousLedger() throws IOException {
			Path file = loadTestFile(SALARY_ENTRY);
			Ledger previousLedger = services.getLedger();
			ChartOfAccounts previousCoa = services.getCoa();

			Files.delete(file);

			assertThrows(FileNotFoundException.class, services::reloadLedger);
			assertSame(previousLedger, services.getLedger());
			assertSame(previousCoa, services.getCoa());
		}

		@Test
		void switchingToMissingFileKeepsLedgerFromOldFile() throws IOException {
			loadTestFile(SALARY_ENTRY);
			Ledger previousLedger = services.getLedger();

			services.startUp(dir.resolve("other.ledger").toString());

			assertThrows(FileNotFoundException.class, services::reloadLedger);
			assertSame(previousLedger, services.getLedger());
		}

		@Test
		void generatesDemoLedgerForClasspathName() throws IOException {
			services.startUp(DEMO_PATH);

			services.reloadLedger();

			Ledger ledger = services.getLedger();
			assertFalse(ledger.getOnlyLedgerEntries().isEmpty());
			assertEquals(0, ledger.getLoadErrorCount());
			assertFalse(ledger.isReadOnly());
			assertTrue(services.getCoa().findAccount("Assets:Bank:My Bank Savings").isPresent());
			assertTrue(services.getCoa().findAccount("Assets:Shares:VDHG").isPresent());
		}

		@Test
		void keepsSameDemoLedgerOnReload() throws IOException {
			services.startUp(DEMO_PATH);
			services.reloadLedger();
			Ledger first = services.getLedger();

			services.reloadLedger();

			assertSame(first, services.getLedger());
		}

		@Test
		void generatesNewDemoLedgerAfterStartUp() throws IOException {
			services.startUp(DEMO_PATH);
			services.reloadLedger();
			Ledger first = services.getLedger();

			services.startUp(DEMO_PATH);
			services.reloadLedger();

			assertNotSame(first, services.getLedger());
		}

		@Test
		void switchesFromDemoToFile() throws IOException {
			services.startUp(DEMO_PATH);
			services.reloadLedger();

			loadTestFile(SALARY_ENTRY);

			assertEquals(1, services.getLedger().getOnlyLedgerEntries().size());
		}
	}

	@Nested
	class Saving {

		@Test
		void failsWithoutFileName() {
			FileSaveFailedException e = assertThrows(FileSaveFailedException.class, services::saveLedger);
			assertTrue(e.getMessage().contains("missing filename"));
		}

		@Test
		void failsForClasspathLedger() throws IOException {
			services.startUp(DEMO_PATH);
			services.reloadLedger();

			assertThrows(FileSaveFailedException.class, services::saveLedger);
		}

		@Test
		void failsForReadOnlyLedger() throws IOException {
			loadTestFile(SALARY_ENTRY + "\n2024/01/11 Broken\n    Assets:Bank  $abc\n    Income:Other\n");

			FileSaveFailedException e = assertThrows(FileSaveFailedException.class, services::saveLedger);
			assertTrue(e.getMessage().contains("read-only"));
		}

		@Test
		void throwsNullPointerWhenStartedButNeverLoaded() {
			services.startUp(dir.resolve("main.ledger").toString());

			assertThrows(NullPointerException.class, services::saveLedger);
		}

		@Test
		void savesUnchangedLedgerAndCanReloadIt() throws IOException {
			Path file = loadTestFile(SALARY_ENTRY);

			services.saveLedger();
			services.reloadLedger();

			assertTrue(Files.readString(file).contains("Salary"));
			assertEquals(1, services.getLedger().getOnlyLedgerEntries().size());
			assertFalse(services.getLedger().isReadOnly());
		}

		@Test
		void failsWhenFileChangedSinceLoad() throws IOException {
			Path file = loadTestFile(SALARY_ENTRY);
			FileTime loaded = Files.getLastModifiedTime(file);
			Files.setLastModifiedTime(file, FileTime.fromMillis(loaded.toMillis() + 10_000));

			FileSaveFailedException e = assertThrows(FileSaveFailedException.class, services::saveLedger);
			assertTrue(e.getMessage().contains("has been updated"));
		}

		@Test
		void failsWhenFileDeletedSinceLoad() throws IOException {
			Path file = loadTestFile(SALARY_ENTRY);
			Files.delete(file);

			assertThrows(FileSaveFailedException.class, services::saveLedger);
			assertFalse(Files.exists(file));
		}
	}

	@Nested
	class AddingEntries {

		@Test
		void addsTransferWritesFileAndRebuildsChartOfAccounts() throws IOException {
			Path file = loadTestFile(SALARY_ENTRY);

			services.addLedgerEntryAndSave(LocalDate.of(2024, 2, 1), "Transfer", new Money("25.00"), "Assets:Savings", "Assets:Bank");

			String saved = Files.readString(file);
			assertTrue(saved.contains("Transfer"));
			assertTrue(saved.contains("Assets:Savings"));
			assertEquals(2, services.getLedger().getOnlyLedgerEntries().size());

			Movement savings = onlyMovement(services.getCoa(), "Assets:Savings");
			assertAmount("-25.00", savings.amount());
			assertEquals("Assets:Bank", savings.sourceAccount());
			assertEquals(2, account(services.getCoa(), "Assets:Bank").getMovements().size());
		}

		@Test
		void savedEntriesSurviveReload() throws IOException {
			loadTestFile(SALARY_ENTRY);
			services.addLedgerEntryAndSave(LocalDate.of(2024, 2, 1), "Transfer", new Money("25.00"), "Assets:Savings", "Assets:Bank");

			services.reloadLedger();

			assertEquals(2, services.getLedger().getOnlyLedgerEntries().size());
			assertFalse(services.getLedger().isReadOnly());
			assertTrue(services.getCoa().findAccount("Assets:Savings").isPresent());
		}

		@Test
		void canSaveTwiceInARow() throws IOException {
			loadTestFile(SALARY_ENTRY);

			services.addLedgerEntryAndSave(LocalDate.of(2024, 2, 1), "First", new Money("10.00"), "Assets:Savings", "Assets:Bank");
			services.addLedgerEntryAndSave(LocalDate.of(2024, 2, 2), "Second", new Money("20.00"), "Assets:Savings", "Assets:Bank");

			assertEquals(3, services.getLedger().getOnlyLedgerEntries().size());
			assertEquals(2, account(services.getCoa(), "Assets:Savings").getMovements().size());
		}

		@Test
		void addsEntryWithPostingList() throws IOException {
			loadTestFile(SALARY_ENTRY);
			List<IPosting> postings = List.of(new Posting("Expenses:Food", new Money("12.50")), new Posting("Assets:Bank", new Money("-12.50")));

			services.addLedgerEntryAndSave(LocalDate.of(2024, 3, 1), "Lunch", postings);

			assertEquals("Assets:Bank", onlyMovement(services.getCoa(), "Expenses:Food").sourceAccount());
		}

		@Test
		void failedSaveKeepsEntryInMemoryButNotInFileOrChartOfAccounts() throws IOException {
			Path file = loadTestFile(SALARY_ENTRY);
			ChartOfAccounts previousCoa = services.getCoa();
			Files.setLastModifiedTime(file, FileTime.fromMillis(Files.getLastModifiedTime(file).toMillis() + 10_000));

			assertThrows(FileSaveFailedException.class, () ->
					services.addLedgerEntryAndSave(LocalDate.of(2024, 2, 1), "Transfer", new Money("25.00"), "Assets:Savings", "Assets:Bank"));

			assertEquals(2, services.getLedger().getOnlyLedgerEntries().size());
			assertFalse(Files.readString(file).contains("Transfer"));
			assertSame(previousCoa, services.getCoa());
			assertTrue(services.getCoa().findAccount("Assets:Savings").isEmpty());
		}
	}

	@Nested
	class MappingEntries {

		private final ChartOfAccounts coa = new ChartOfAccounts(LocalDate.now());
		private final LocalDate date = LocalDate.of(2024, 1, 1);

		private void map(IPosting... postings) {
			services.mapLedgerEntryToPostings(coa, new LedgerEntry(date, "Test", List.of(postings)));
		}

		@Test
		void ignoresEntryWithSinglePosting() {
			map(new Posting("Assets:Bank", new Money("10.00")));

			assertEquals(0, coa.totalAccounts());
		}

		@Test
		void recordsCommissionOnEveryMovement() {
			map(new Posting("Assets:Bank", new Money("-110.00")),
					new Posting(AccountConstants.COMMISSION, new Money("10.00")),
					new Posting("Assets:Shares:XYZ", new Money("100.00")));

			assertEquals(3, coa.totalAccounts());
			for (String name : List.of("Assets:Bank", AccountConstants.COMMISSION, "Assets:Shares:XYZ")) {
				assertAmount("10.00", onlyMovement(coa, name).commission());
			}
		}

		@Test
		void recordsZeroCommissionWithoutCommissionPosting() {
			map(new Posting("Assets:Bank", new Money("-10.00")), new Posting("Expenses:Food", new Money("10.00")));

			assertAmount("0", onlyMovement(coa, "Expenses:Food").commission());
		}

		@Test
		void dropsBalancedEntryWhosePostingsCannotBePaired() {
			map(new Posting("Assets:A", new Money("-60.00")),
					new Posting("Assets:B", new Money("-40.00")),
					new Posting("Expenses:C", new Money("70.00")),
					new Posting("Expenses:D", new Money("30.00")));

			assertEquals(0, coa.totalAccounts());
		}

		@Test
		void pairsMatchingPostingsThenUsesLargestPositiveAsSource() {
			map(new Posting("Assets:A", new Money("-30.00")),
					new Posting("Assets:B", new Money("-70.00")),
					new Posting("Expenses:C", new Money("30.00")),
					new Posting("Expenses:D", new Money("40.00")),
					new Posting("Expenses:E", new Money("30.00")));

			assertEquals(5, coa.totalAccounts());
			assertEquals("Expenses:C", onlyMovement(coa, "Assets:A").sourceAccount());
			assertEquals("Assets:A", onlyMovement(coa, "Expenses:C").sourceAccount());
			assertEquals("Assets:B", onlyMovement(coa, "Expenses:D").sourceAccount());
			assertEquals("Expenses:D", onlyMovement(coa, "Assets:B").sourceAccount());
			assertEquals("Expenses:D", onlyMovement(coa, "Expenses:E").sourceAccount());
		}

		@Test
		void usesLargestNegativeAsSourceWhenNothingPairs() {
			map(new Posting("Assets:A", new Money("-50.00")),
					new Posting("Assets:B", new Money("-60.00")),
					new Posting("Expenses:C", new Money("30.00")),
					new Posting("Expenses:D", new Money("35.00")),
					new Posting("Expenses:E", new Money("45.00")));

			assertEquals(5, coa.totalAccounts());
			for (String name : List.of("Assets:A", "Expenses:C", "Expenses:D", "Expenses:E")) {
				assertEquals("Assets:B", onlyMovement(coa, name).sourceAccount(), name);
			}
			assertEquals("Assets:A", onlyMovement(coa, "Assets:B").sourceAccount());
		}

		@Test
		void addsToExistingAccounts() {
			map(new Posting("Assets:Bank", new Money("-10.00")), new Posting("Expenses:Food", new Money("10.00")));
			map(new Posting("Assets:Bank", new Money("-5.00")), new Posting("Expenses:Food", new Money("5.00")));

			assertEquals(2, coa.totalAccounts());
			assertEquals(2, account(coa, "Assets:Bank").getMovements().size());
		}
	}
}