package com.hz.mymoney.data.services;

import com.hz.mymoney.data.models.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PriceHistoryServicesTests {

	private static final String LEDGER = PriceHistoryServices.LEDGER_HISTORY_FILE;
	private static final String QUICKEN = PriceHistoryServices.QUICKEN_HISTORY_FILE;
	private static final String DEMO = PriceHistoryServices.DEMO_HISTORY_FILE;

	@TempDir
	Path tempDir;

	private ResourceLoader resourceLoader;
	private PriceHistoryServices services;

	@BeforeEach
	void setUp() {
		resourceLoader = mock(ResourceLoader.class);
		services = new PriceHistoryServices(resourceLoader);
	}

	private Path writeFile(String name, String content, long mtimeMillis) throws IOException {
		Path path = tempDir.resolve(name);
		Files.writeString(path, content);
		Files.setLastModifiedTime(path, FileTime.fromMillis(mtimeMillis));
		return path;
	}

	private void loadLedger(String content) throws IOException {
		Path path = writeFile("prices.ledger", content, 1_000_000L);
		services.startUp(LEDGER, path.toString());
		services.reloadCommodities();
	}

	private static void assertAmount(String expected, Money actual) {
		assertEquals(0, actual.compareTo(new Money(expected)), () -> "expected " + expected + " but was " + actual);
	}

	private static LocalDate date(int y, int m, int d) {
		return LocalDate.of(y, m, d);
	}

	// --- No file configured ---

	@Test
	void reloadWithoutStartUpGivesEmptyHistory() throws IOException {
		services.reloadCommodities();

		assertNotNull(services.getInvestmentHistory());
		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
	}

	@Test
	void startUpWithNullFileNameGivesEmptyHistory() throws IOException {
		services.startUp(LEDGER, null);
		services.reloadCommodities();

		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
	}

	@Test
	void unknownHistoryTypeThrows() {
		services.startUp("csv", tempDir.resolve("x").toString());

		IllegalStateException e = assertThrows(IllegalStateException.class, services::reloadCommodities);
		assertEquals("Unexpected value: csv", e.getMessage());
	}

	// --- Ledger file parsing ---

	@Test
	void ledgerFileLoadsPriceLines() throws IOException {
		loadLedger("""
				P 2025-01-01 NSC 150.25 USD
				P 2025-02-01 NSC 160.50 USD
				P 2025-01-15 VDHG 74
				""");

		var map = services.getInvestmentHistory().commodityMap();
		assertEquals(2, map.size());
		assertEquals(2, map.get("NSC").size());
		assertEquals(1, map.get("VDHG").size());
	}

	@Test
	void ledgerFileIgnoresLinesNotStartingWithP() throws IOException {
		loadLedger("""
				; a comment
				2025-01-01 Opening balance
				    Assets:Bank  $10

				P 2025-01-01 NSC 150.25 USD
				""");

		var map = services.getInvestmentHistory().commodityMap();
		assertEquals(1, map.size());
		assertTrue(map.containsKey("NSC"));
	}

	@Test
	void ledgerFileAcceptsSlashDatesAndShortDates() throws IOException {
		loadLedger("""
				P 2025/03/04 AAA 1.00
				P 2025-3-5 BBB 2.00
				P 2025/3/6 CCC 3.00
				""");

		assertAmount("1.00", services.getInvestmentValue("AAA", date(2025, 3, 5)));
		assertAmount("2.00", services.getInvestmentValue("BBB", date(2025, 3, 6)));
		assertAmount("3.00", services.getInvestmentValue("CCC", date(2025, 3, 7)));
	}

	@Test
	void ledgerFileAcceptsValuesWithCurrencySymbol() throws IOException {
		loadLedger("P 2025-01-01 NSC $150.25\n");

		assertAmount("150.25", services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	@Test
	void ledgerValueWithoutSymbolIsAustralianDollars() throws IOException {
		loadLedger("P 2025-01-01 NSC 150.25 USD\n");

		assertEquals(new Money("150.25"), services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	@Test
	void ledgerFileSkipsBadLineAndKeepsLoading() throws IOException {
		loadLedger("""
				P 2025-01-01 NSC 150.25 USD
				P 2025-02-01 NSC 150,25 USD
				P 2025-03-01 VDHG 74
				""");

		var map = services.getInvestmentHistory().commodityMap();
		assertEquals(2, map.size());
		assertEquals(1, map.get("NSC").size());
		assertAmount("74", services.getInvestmentValue("VDHG", date(2025, 3, 2)));
	}

	@Test
	void ledgerFileSkipsIncompleteAndNonPriceLinesStartingWithP() throws IOException {
		loadLedger("""
				Payee Groceries
				P 2025-01-01
				P
				P 2025-02-01 NSC 160.00
				""");

		var map = services.getInvestmentHistory().commodityMap();
		assertEquals(1, map.size());
		assertEquals(1, map.get("NSC").size());
	}

	@Test
	void ledgerFileAcceptsExtraWhitespaceBetweenFields() throws IOException {
		loadLedger("P  2025-01-01\tNSC   150.25 USD\n");

		assertAmount("150.25", services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	@Test
	void ledgerFileWithBadDateKeepsEarlierEntriesWithoutThrowing() throws IOException {
		loadLedger("""
				P 2025-01-01 NSC 150.25
				P not-a-date NSC 160.00
				P 2025-03-01 NSC 170.00
				""");

		assertEquals(2, services.getInvestmentHistory().commodityMap().get("NSC").size());
	}

	@Test
	void missingLedgerFileDoesNotThrowAndGivesEmptyHistory() throws IOException {
		services.startUp(LEDGER, tempDir.resolve("missing.ledger").toString());

		assertDoesNotThrow(services::reloadCommodities);
		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
		assertAmount("0", services.getInvestmentValue("NSC", date(2025, 1, 1)));
	}

	@Test
	void ledgerFileCreatedAfterMissingIsLoadedOnNextReload() throws IOException {
		Path path = tempDir.resolve("later.ledger");
		services.startUp(LEDGER, path.toString());
		services.reloadCommodities();

		writeFile("later.ledger", "P 2025-01-01 NSC 150.25\n", 1_000_000L);
		services.reloadCommodities();

		assertAmount("150.25", services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	@Test
	void missingLedgerFileKeepsPreviouslyLoadedHistory() throws IOException {
		loadLedger("P 2025-01-01 NSC 150.25\n");
		var loaded = services.getInvestmentHistory();

		services.startUp(LEDGER, tempDir.resolve("missing.ledger").toString());
		services.reloadCommodities();

		assertSame(loaded, services.getInvestmentHistory());
	}

	@Test
	void emptyLedgerFileGivesEmptyHistory() throws IOException {
		loadLedger("");

		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
	}

	// --- Ledger file reload ---

	@Test
	void unchangedLedgerFileIsNotReloaded() throws IOException {
		Path path = writeFile("prices.ledger", "P 2025-01-01 NSC 150.25\n", 1_000_000L);
		services.startUp(LEDGER, path.toString());
		services.reloadCommodities();
		var first = services.getInvestmentHistory();

		Files.writeString(path, "P 2025-01-01 OTHER 1.00\n");
		Files.setLastModifiedTime(path, FileTime.fromMillis(1_000_000L));
		services.reloadCommodities();

		assertSame(first, services.getInvestmentHistory());
		assertTrue(services.getInvestmentHistory().commodityMap().containsKey("NSC"));
		assertFalse(services.getInvestmentHistory().commodityMap().containsKey("OTHER"));
	}

	@Test
	void changedLedgerFileIsReloaded() throws IOException {
		Path path = writeFile("prices.ledger", "P 2025-01-01 NSC 150.25\n", 1_000_000L);
		services.startUp(LEDGER, path.toString());
		services.reloadCommodities();

		Files.writeString(path, "P 2025-01-01 OTHER 1.00\n");
		Files.setLastModifiedTime(path, FileTime.fromMillis(2_000_000L));
		services.reloadCommodities();

		var map = services.getInvestmentHistory().commodityMap();
		assertFalse(map.containsKey("NSC"));
		assertTrue(map.containsKey("OTHER"));
	}

	@Test
	void startUpForcesReloadOfUnchangedFile() throws IOException {
		Path path = writeFile("prices.ledger", "P 2025-01-01 NSC 150.25\n", 1_000_000L);
		services.startUp(LEDGER, path.toString());
		services.reloadCommodities();
		var first = services.getInvestmentHistory();

		services.startUp(LEDGER, path.toString());
		services.reloadCommodities();

		assertNotSame(first, services.getInvestmentHistory());
	}

	@Test
	void journalUpdatesSurviveReloadOfUnchangedFile() throws IOException {
		loadLedger("P 2025-01-01 NSC 150.25\n");
		services.updateFromJournal(date(2025, 2, 1), "NSC", new Money("170.00"));

		services.reloadCommodities();

		assertEquals(2, services.getInvestmentHistory().commodityMap().get("NSC").size());
	}

	@Test
	void journalUpdatesAreLostWhenFileChanges() throws IOException {
		Path path = writeFile("prices.ledger", "P 2025-01-01 NSC 150.25\n", 1_000_000L);
		services.startUp(LEDGER, path.toString());
		services.reloadCommodities();
		services.updateFromJournal(date(2025, 2, 1), "NSC", new Money("170.00"));

		Files.setLastModifiedTime(path, FileTime.fromMillis(2_000_000L));
		services.reloadCommodities();

		assertEquals(1, services.getInvestmentHistory().commodityMap().get("NSC").size());
	}

	// --- Classpath resources ---

	@Test
	void classpathResourceIsLoadedThroughResourceLoader() throws IOException {
		when(resourceLoader.getResource("classpath:prices.ledger"))
				.thenReturn(new ByteArrayResource("P 2025-01-01 NSC 150.25\n".getBytes(StandardCharsets.UTF_8)));
		services.startUp(LEDGER, "classpath:prices.ledger");

		services.reloadCommodities();

		assertAmount("150.25", services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	@Test
	void classpathResourceIsReloadedEveryTime() throws IOException {
		when(resourceLoader.getResource("classpath:prices.ledger"))
				.thenReturn(new ByteArrayResource("P 2025-01-01 NSC 150.25\n".getBytes(StandardCharsets.UTF_8)))
				.thenReturn(new ByteArrayResource("P 2025-01-01 OTHER 1.00\n".getBytes(StandardCharsets.UTF_8)));
		services.startUp(LEDGER, "classpath:prices.ledger");

		services.reloadCommodities();
		services.reloadCommodities();

		var map = services.getInvestmentHistory().commodityMap();
		assertFalse(map.containsKey("NSC"));
		assertTrue(map.containsKey("OTHER"));
	}

	@Test
	void missingClasspathResourceDoesNotThrowAndGivesEmptyHistory() {
		services = new PriceHistoryServices(new DefaultResourceLoader());
		services.startUp(LEDGER, "classpath:does-not-exist.ledger");

		assertDoesNotThrow(services::reloadCommodities);
		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
	}

	@Test
	void classpathResourceReadErrorKeepsPreviouslyLoadedHistory() throws IOException {
		Resource broken = mock(Resource.class);
		when(broken.getInputStream()).thenThrow(new IOException("boom"));
		when(resourceLoader.getResource("classpath:prices.ledger"))
				.thenReturn(new ByteArrayResource("P 2025-01-01 NSC 150.25\n".getBytes(StandardCharsets.UTF_8)))
				.thenReturn(broken);
		services.startUp(LEDGER, "classpath:prices.ledger");
		services.reloadCommodities();

		assertDoesNotThrow(services::reloadCommodities);
		assertAmount("150.25", services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	// --- Demo files ---

	@Test
	void demoFileIsLoaded() throws IOException {
		Path path = writeFile("demo.ledger", "P 2025-01-01 NSC 150.25\n", 1_000_000L);
		services.startUp(DEMO, path.toString());

		services.reloadCommodities();

		assertTrue(services.getInvestmentHistory().commodityMap().containsKey("NSC"));
	}

	@Test
	void demoFileIsNotReloadedOnceItHasEntries() throws IOException {
		Path path = writeFile("demo.ledger", "P 2025-01-01 NSC 150.25\n", 1_000_000L);
		services.startUp(DEMO, path.toString());
		services.reloadCommodities();
		var first = services.getInvestmentHistory();

		Files.writeString(path, "P 2025-01-01 OTHER 1.00\n");
		Files.setLastModifiedTime(path, FileTime.fromMillis(2_000_000L));
		services.startUp(DEMO, path.toString());
		services.reloadCommodities();

		assertSame(first, services.getInvestmentHistory());
		assertFalse(services.getInvestmentHistory().commodityMap().containsKey("OTHER"));
	}

	@Test
	void emptyDemoFileIsLoadedAgain() throws IOException {
		Path path = writeFile("demo.ledger", "", 1_000_000L);
		services.startUp(DEMO, path.toString());
		services.reloadCommodities();

		Files.writeString(path, "P 2025-01-01 NSC 150.25\n");
		Files.setLastModifiedTime(path, FileTime.fromMillis(2_000_000L));
		services.reloadCommodities();

		assertTrue(services.getInvestmentHistory().commodityMap().containsKey("NSC"));
	}

	@Test
	void demoClasspathResourceIsLoaded() throws IOException {
		when(resourceLoader.getResource("classpath:demo.ledger"))
				.thenReturn(new ByteArrayResource("P 2025-01-01 NSC 150.25\n".getBytes(StandardCharsets.UTF_8)));
		services.startUp(DEMO, "classpath:demo.ledger");

		services.reloadCommodities();

		assertTrue(services.getInvestmentHistory().commodityMap().containsKey("NSC"));
	}

	// --- Quicken files ---

	private void loadQuicken(String content) throws IOException {
		Path path = writeFile("prices.csv", content, 1_000_000L);
		services.startUp(QUICKEN, path.toString());
		services.reloadCommodities();
	}

	@Test
	void quickenFileLoadsCsvLines() throws IOException {
		loadQuicken("""
				VDHG, 74, 16/4/26
				VDHG, 75.50, 17/4/26
				NSC, 1.25, 1/1/25
				""");

		var map = services.getInvestmentHistory().commodityMap();
		assertEquals(2, map.size());
		assertAmount("75.50", services.getInvestmentValue("VDHG", date(2026, 4, 18)));
		assertAmount("74", services.getInvestmentValue("VDHG", date(2026, 4, 17)));
		assertAmount("1.25", services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	@Test
	void quickenFileAcceptsValuesWithCurrencySymbol() throws IOException {
		loadQuicken("VDHG, $74.50, 16/4/26\n");

		assertAmount("74.50", services.getInvestmentValue("VDHG", date(2026, 4, 17)));
	}

	@Test
	void quickenFileAcceptsCommasWithoutSpaces() throws IOException {
		loadQuicken("VDHG,74,16/4/26\n");

		assertAmount("74", services.getInvestmentValue("VDHG", date(2026, 4, 17)));
	}

	@Test
	void quickenFileAcceptsThousandsSeparatorInValue() throws IOException {
		loadQuicken("VDHG, $1,234.50, 16/4/26\n");

		assertAmount("1234.50", services.getInvestmentValue("VDHG", date(2026, 4, 17)));
	}

	@Test
	void quickenFileIgnoresBlankLinesAndSkipsIncompleteOnes() throws IOException {
		loadQuicken("""
				VDHG, 74, 16/4/26

				NSC, 1.25
				, 1, 16/4/26
				AAA, 1, 16/4/26
				""");

		var map = services.getInvestmentHistory().commodityMap();
		assertEquals(2, map.size());
		assertTrue(map.containsKey("VDHG"));
		assertTrue(map.containsKey("AAA"));
	}

	@Test
	void quickenFileSkipsBadLineAndKeepsLoading() throws IOException {
		loadQuicken("""
				VDHG, 74, 16/4/26
				NSC, abc, 16/4/26
				AAA, 1, 16/4/26
				""");

		var map = services.getInvestmentHistory().commodityMap();
		assertEquals(2, map.size());
		assertTrue(map.containsKey("VDHG"));
		assertTrue(map.containsKey("AAA"));
		assertFalse(map.containsKey("NSC"));
	}

	@Test
	void quickenFileRejectsLedgerStyleDates() throws IOException {
		loadQuicken("VDHG, 74, 2026-04-16\n");

		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
	}

	@Test
	void missingQuickenFileDoesNotThrowAndGivesEmptyHistory() {
		services.startUp(QUICKEN, tempDir.resolve("missing.csv").toString());

		assertDoesNotThrow(services::reloadCommodities);
		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
	}

	@Test
	void missingQuickenFileKeepsPreviouslyLoadedHistory() throws IOException {
		loadQuicken("VDHG, 74, 16/4/26\n");
		var loaded = services.getInvestmentHistory();

		services.startUp(QUICKEN, tempDir.resolve("missing.csv").toString());
		services.reloadCommodities();

		assertSame(loaded, services.getInvestmentHistory());
	}

	@Test
	void unchangedQuickenFileIsNotReloaded() throws IOException {
		loadQuicken("VDHG, 74, 16/4/26\n");
		var first = services.getInvestmentHistory();

		services.reloadCommodities();

		assertSame(first, services.getInvestmentHistory());
	}

	@Test
	void changedQuickenFileIsReloaded() throws IOException {
		Path path = writeFile("prices.csv", "VDHG, 74, 16/4/26\n", 1_000_000L);
		services.startUp(QUICKEN, path.toString());
		services.reloadCommodities();

		Files.writeString(path, "NSC, 1, 16/4/26\n");
		Files.setLastModifiedTime(path, FileTime.fromMillis(2_000_000L));
		services.reloadCommodities();

		var map = services.getInvestmentHistory().commodityMap();
		assertFalse(map.containsKey("VDHG"));
		assertTrue(map.containsKey("NSC"));
	}

	// --- Value lookups ---

	@Test
	void investmentValueIsLatestPriceStrictlyBeforeDate() throws IOException {
		loadLedger("""
				P 2025-01-01 NSC 100
				P 2025-02-01 NSC 200
				P 2025-03-01 NSC 300
				""");

		assertAmount("200", services.getInvestmentValue("NSC", date(2025, 3, 1)));
		assertAmount("300", services.getInvestmentValue("NSC", date(2025, 3, 2)));
		assertAmount("200", services.getInvestmentValue("NSC", date(2025, 2, 15)));
	}

	@Test
	void investmentValueIgnoresFileOrder() throws IOException {
		loadLedger("""
				P 2025-03-01 NSC 300
				P 2025-01-01 NSC 100
				P 2025-02-01 NSC 200
				""");

		assertAmount("300", services.getInvestmentValue("NSC", date(2025, 12, 31)));
	}

	@Test
	void investmentValueBeforeFirstPriceIsZero() throws IOException {
		loadLedger("P 2025-01-01 NSC 100\n");

		assertEquals(Money.ZERO, services.getInvestmentValue("NSC", date(2025, 1, 1)));
	}

	@Test
	void unknownCodeValueIsZero() throws IOException {
		loadLedger("P 2025-01-01 NSC 100\n");

		assertEquals(Money.ZERO, services.getInvestmentValue("XYZ", date(2025, 6, 1)));
		assertEquals(Money.ZERO, services.getPreviousInvestmentValue("XYZ", date(2025, 6, 1)));
	}

	@Test
	void previousInvestmentValueIsSecondLatestPriceBeforeDate() throws IOException {
		loadLedger("""
				P 2025-01-01 NSC 100
				P 2025-02-01 NSC 200
				P 2025-03-01 NSC 300
				""");

		assertAmount("200", services.getPreviousInvestmentValue("NSC", date(2025, 3, 2)));
		assertAmount("100", services.getPreviousInvestmentValue("NSC", date(2025, 3, 1)));
	}

	@Test
	void previousInvestmentValueWithOnePriceIsZero() throws IOException {
		loadLedger("""
				P 2025-01-01 NSC 100
				P 2025-02-01 NSC 200
				""");

		assertEquals(Money.ZERO, services.getPreviousInvestmentValue("NSC", date(2025, 1, 15)));
		assertEquals(Money.ZERO, services.getPreviousInvestmentValue("NSC", date(2025, 1, 1)));
	}

	@Test
	void secondPriceOnSameDateIsIgnored() throws IOException {
		loadLedger("""
				P 2025-01-01 NSC 100
				P 2025-01-01 NSC 999
				""");

		assertEquals(1, services.getInvestmentHistory().commodityMap().get("NSC").size());
		assertAmount("100", services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	@Test
	void valueLookupBeforeAnyLoadThrows() {
		assertThrows(NullPointerException.class, () -> services.getInvestmentValue("NSC", date(2025, 1, 1)));
	}

	// --- Journal updates ---

	@Test
	void journalPriceLineAddsEntry() throws IOException {
		loadLedger("P 2025-01-01 NSC 100\n");

		services.updateFromJournal("P 2025-02-01 NSC 200 USD");

		assertAmount("200", services.getInvestmentValue("NSC", date(2025, 2, 2)));
	}

	@Test
	void journalPriceLineAddsNewCommodity() throws IOException {
		loadLedger("");

		services.updateFromJournal("P 2025-02-01 NEW 5.5");

		assertAmount("5.5", services.getInvestmentValue("NEW", date(2025, 2, 2)));
	}

	@Test
	void journalLineNotStartingWithPIsIgnored() throws IOException {
		loadLedger("");

		services.updateFromJournal("2025-02-01 Groceries");
		services.updateFromJournal("    Assets:Bank  $10");
		services.updateFromJournal("");

		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
	}

	@Test
	void journalLineStartingWithPButNotAPriceIsIgnored() throws IOException {
		loadLedger("");

		assertDoesNotThrow(() -> services.updateFromJournal("Payee"));
		assertDoesNotThrow(() -> services.updateFromJournal("P 2025-01-01 NSC"));
		assertDoesNotThrow(() -> services.updateFromJournal("P 2025-01-01 NSC abc"));

		assertTrue(services.getInvestmentHistory().commodityMap().isEmpty());
	}

	@Test
	void journalTradeAddsEntry() throws IOException {
		loadLedger("P 2025-01-01 NSC 100\n");

		services.updateFromJournal(date(2025, 2, 1), "NSC", new Money("150"));

		assertAmount("150", services.getInvestmentValue("NSC", date(2025, 2, 2)));
		assertAmount("100", services.getPreviousInvestmentValue("NSC", date(2025, 2, 2)));
	}

	@Test
	void journalTradeOnSameDateAsFilePriceIsIgnored() throws IOException {
		loadLedger("P 2025-01-01 NSC 100\n");

		services.updateFromJournal(date(2025, 1, 1), "NSC", new Money("150"));

		assertAmount("100", services.getInvestmentValue("NSC", date(2025, 1, 2)));
	}

	@Test
	void journalUpdateBeforeAnyLoadThrows() {
		assertThrows(NullPointerException.class,
				() -> services.updateFromJournal(date(2025, 1, 1), "NSC", new Money("1")));
	}
}
