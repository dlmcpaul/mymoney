package com.hz.mymoney.ui.services;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.Schedule;
import com.hz.mymoney.data.models.ledger.IPosting;
import com.hz.mymoney.data.models.ledger.LedgerEntry;
import com.hz.mymoney.data.models.ledger.Posting;
import com.hz.mymoney.data.services.LedgerServices;
import com.hz.mymoney.data.services.PriceHistoryServices;
import com.hz.mymoney.data.services.SchedulesServices;
import com.hz.mymoney.data.services.StartupServices;
import com.hz.mymoney.ui.exceptions.InvalidJournalEntryException;
import com.hz.mymoney.ui.exceptions.ValidationException;
import com.hz.mymoney.ui.models.inputs.BasicJournalInput;
import com.hz.mymoney.ui.models.inputs.DistributionTypeInput;
import com.hz.mymoney.ui.models.inputs.DividendJournalInput;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.hz.mymoney.configuration.AccountConstants.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class FileUpdateServiceTests {
	private static final LocalDate DATE = LocalDate.of(2026, 3, 15);
	private static final String SHARES = "Assets:Investments:Shares:VAS";
	private static final String BANK = "Assets:Bank:Everyday";
	private static final String IMPUTATION = "Assets:Tax:Imputation";
	private static final String EXPENSE = "Expenses:Utilities:Electricity";

	private LedgerServices ledgerServices;
	private SchedulesServices schedulesServices;
	private PriceHistoryServices sharePriceServices;
	private StartupServices startupServices;
	private FileUpdateService service;

	@BeforeEach
	void setUp() {
		ledgerServices = mock(LedgerServices.class);
		schedulesServices = mock(SchedulesServices.class);
		sharePriceServices = mock(PriceHistoryServices.class);
		startupServices = mock(StartupServices.class);
		service = new FileUpdateService(ledgerServices, schedulesServices, sharePriceServices, startupServices);
	}

	private static List<BigDecimal> amounts(String... values) {
		return Arrays.stream(values).map(v -> v == null ? null : new BigDecimal(v)).toList();
	}

	private static void assertAmount(String expected, Money actual) {
		assertEquals(0, new BigDecimal(expected).compareTo(actual.amount()),
				"expected " + expected + " but was " + actual.amount());
	}

	// ---------- basic journal ----------

	private static BasicJournalInput basic(List<BigDecimal> amounts) {
		BasicJournalInput input = new BasicJournalInput();
		input.setJournalDate(DATE);
		input.setDescription("Groceries");
		input.setAccounts(List.of(EXPENSE, BANK));
		input.setAmounts(amounts);
		return input;
	}

	@Test
	void basicJournalUsesFirstAmountAndFirstAndLastAccounts() {
		service.addNewTransaction(basic(amounts("42.50", "99.00")));

		ArgumentCaptor<Money> amount = ArgumentCaptor.forClass(Money.class);
		verify(ledgerServices).addLedgerEntryAndSave(eq(DATE), eq("Groceries"), amount.capture(), eq(EXPENSE), eq(BANK));
		assertAmount("42.50", amount.getValue());
	}

	@Test
	void basicJournalFallsBackToLastAmountWhenFirstIsMissing() {
		service.addNewTransaction(basic(amounts(null, "17.25")));

		ArgumentCaptor<Money> amount = ArgumentCaptor.forClass(Money.class);
		verify(ledgerServices).addLedgerEntryAndSave(eq(DATE), eq("Groceries"), amount.capture(), eq(EXPENSE), eq(BANK));
		assertAmount("17.25", amount.getValue());
	}

	// ---------- distribution journal ----------

	private static DistributionTypeInput distribution(String type, List<BigDecimal> amounts) {
		DistributionTypeInput input = new DistributionTypeInput();
		input.setJournalDate(DATE);
		input.setDistributionType(type);
		input.setAccounts(List.of(SHARES, BANK));
		input.setAmounts(amounts);
		return input;
	}

	@ParameterizedTest
	@CsvSource({
			"distribution,   Distribution from VAS",
			"capital-gain,   Capital Gain from VAS",
			"capital-return, Capital Return from VAS"
	})
	void distributionTypeSetsDescriptionAndIncomeAccount(String type, String description) {
		String expectedSource = switch (type) {
			case "distribution" -> DISTRIBUTION_INCOME;
			case "capital-gain" -> CAPITAL_GAINS_INCOME;
			default -> CAPITAL_RETURN_INCOME;
		};

		service.addNewTransaction(distribution(type, amounts("123.45")));

		ArgumentCaptor<Money> amount = ArgumentCaptor.forClass(Money.class);
		verify(ledgerServices).addLedgerEntryAndSave(eq(DATE), eq(description), amount.capture(), eq(expectedSource), eq(BANK));
		assertAmount("123.45", amount.getValue());
	}

	@Test
	void distributionCodeIsTextAfterLastColon() {
		DistributionTypeInput input = distribution("distribution", amounts("10"));
		input.setAccounts(List.of("VGS", BANK));

		service.addNewTransaction(input);

		verify(ledgerServices).addLedgerEntryAndSave(eq(DATE), eq("Distribution from VGS"), any(Money.class), anyString(), eq(BANK));
	}

	@Test
	void distributionFallsBackToLastAmountWhenFirstIsMissing() {
		service.addNewTransaction(distribution("distribution", amounts(null, "8.80")));

		ArgumentCaptor<Money> amount = ArgumentCaptor.forClass(Money.class);
		verify(ledgerServices).addLedgerEntryAndSave(any(), anyString(), amount.capture(), anyString(), anyString());
		assertAmount("8.80", amount.getValue());
	}

	@Test
	void unknownDistributionTypeIsRejectedWithoutSaving() {
		DistributionTypeInput input = distribution("bonus", amounts("10"));

		InvalidJournalEntryException ex = assertThrows(InvalidJournalEntryException.class, () -> service.addNewTransaction(input));

		assertEquals("Unexpected value: bonus", ex.getMessage());
		verifyNoInteractions(ledgerServices);
	}

	// ---------- dividend journal ----------

	private static DividendJournalInput dividend(String franked, String unfranked, String imputation) {
		DividendJournalInput input = new DividendJournalInput();
		input.setJournalDate(DATE);
		input.setAccounts(List.of(SHARES, BANK, IMPUTATION));
		input.setAmounts(amounts(franked, unfranked, imputation));
		return input;
	}

	@SuppressWarnings("unchecked")
	private List<IPosting> capturedDividendPostings(String expectedDescription) {
		ArgumentCaptor<List<IPosting>> postings = ArgumentCaptor.forClass(List.class);
		verify(ledgerServices).addLedgerEntryAndSave(eq(DATE), eq(expectedDescription), postings.capture());
		return postings.getValue();
	}

	private static void assertPosting(IPosting posting, String account, String amount, String note) {
		assertEquals(account, posting.getAccount());
		assertAmount(amount, posting.getAmount());
		assertEquals(note, posting.getNote());
	}

	@Test
	void fullyFrankedDividendPostsCashImputationAndBothIncomeLines() {
		service.addNewTransaction(dividend("70.00", "0", "30.00"));

		List<IPosting> postings = capturedDividendPostings("Franked Dividend from VAS");
		assertEquals(4, postings.size());
		assertPosting(postings.get(0), BANK, "70.00", null);
		assertPosting(postings.get(1), IMPUTATION, "30.00", "Tax Credit from VAS");
		assertPosting(postings.get(2), FRANKED_DIVIDEND, "-70.00", "Franked Dividend from VAS");
		assertPosting(postings.get(3), TAX_CREDIT, "-30.00", "Tax Credit from VAS");
		assertTrue(new LedgerEntry(DATE, "check", new ArrayList<>(postings)).isBalanced());
	}

	@Test
	void unfrankedDividendPostsOnlyCashAndUnfrankedIncome() {
		service.addNewTransaction(dividend("0", "50.00", "0"));

		List<IPosting> postings = capturedDividendPostings("Dividend from VAS");
		assertEquals(2, postings.size());
		assertPosting(postings.get(0), BANK, "50.00", null);
		assertPosting(postings.get(1), UNFRANKED_DIVIDEND, "-50.00", "Unfranked Dividend from VAS");
	}

	@Test
	void partlyFrankedDividendPostsCashTotalAndAllIncomeLines() {
		service.addNewTransaction(dividend("70.00", "20.00", "30.00"));

		List<IPosting> postings = capturedDividendPostings("Dividend from VAS");
		assertEquals(5, postings.size());
		assertPosting(postings.get(0), BANK, "90.00", null);
		assertPosting(postings.get(1), IMPUTATION, "30.00", "Tax Credit from VAS");
		assertPosting(postings.get(2), FRANKED_DIVIDEND, "-70.00", "Franked Dividend from VAS");
		assertPosting(postings.get(3), TAX_CREDIT, "-30.00", "Tax Credit from VAS");
		assertPosting(postings.get(4), UNFRANKED_DIVIDEND, "-20.00", "Unfranked Dividend from VAS");
		assertTrue(new LedgerEntry(DATE, "check", new ArrayList<>(postings)).isBalanced());
	}

	@Test
	void frankedAmountWithoutFrankingCreditIsRejected() {
		ValidationException ex = assertThrows(ValidationException.class,
				() -> service.addNewTransaction(dividend("70.00", "0", "0")));

		assertEquals("Franked Amount with no Franking Credit", ex.getMessage());
		verifyNoInteractions(ledgerServices);
	}

	@Test
	void frankingCreditWithoutFrankedAmountIsRejected() {
		ValidationException ex = assertThrows(ValidationException.class,
				() -> service.addNewTransaction(dividend("0", "50.00", "30.00")));

		assertEquals("Franking Credit with no Franked Amount", ex.getMessage());
		verifyNoInteractions(ledgerServices);
	}

	// ---------- save / skip ----------

	@Test
	void saveDataSavesLedgerAndSchedules() {
		service.saveData();

		verify(ledgerServices).saveLedger();
		verify(schedulesServices).saveSchedules();
	}

	private static Schedule schedule(String recurrence) {
		List<IPosting> postings = new ArrayList<>();
		postings.add(new Posting(EXPENSE, new BigDecimal("100.00"), "Quarterly bill"));
		postings.add(new Posting(BANK, new BigDecimal("-100.00")));
		return new Schedule(recurrence, new LedgerEntry(LocalDate.of(2026, 1, 15), "Electricity bill", postings));
	}

	@Test
	void skipScheduleRollsForwardThenSaves() {
		Schedule schedule = schedule("1m");

		service.skipSchedule(schedule);

		InOrder order = inOrder(schedulesServices);
		order.verify(schedulesServices).scheduleRollForward(schedule);
		order.verify(schedulesServices).saveSchedules();
		verifyNoInteractions(ledgerServices);
	}

	// ---------- post schedule ----------

	@Test
	void postScheduleRollsForwardAddsEntryThenSavesSchedules() {
		Schedule schedule = schedule("1m");

		service.postSchedule(schedule, amounts("120.00", "-120.00"));

		InOrder order = inOrder(schedulesServices, ledgerServices);
		order.verify(schedulesServices).scheduleRollForward(schedule);
		order.verify(ledgerServices).addLedgerEntryAndSave(any(LedgerEntry.class));
		order.verify(schedulesServices).saveSchedules();
	}

	@Test
	void postedScheduleEntryIsDatedTodayAndKeepsDescriptionAndNotes() {
		ArgumentCaptor<LedgerEntry> entry = ArgumentCaptor.forClass(LedgerEntry.class);
		LocalDate before = LocalDate.now();

		service.postSchedule(schedule("1m"), amounts("120.00", "-120.00"));

		verify(ledgerServices).addLedgerEntryAndSave(entry.capture());
		LocalDate posted = entry.getValue().getDate();
		assertTrue(!posted.isBefore(before) && !posted.isAfter(LocalDate.now()));
		assertEquals("Electricity bill", entry.getValue().getDescription());
		assertPosting(entry.getValue().getPostings().get(0), EXPENSE, "120.00", "Quarterly bill");
		assertPosting(entry.getValue().getPostings().get(1), BANK, "-120.00", null);
	}

	@Test
	void postScheduleWithoutOverridesIsRejected() {
		ValidationException ex = assertThrows(ValidationException.class,
				() -> service.postSchedule(schedule("1m"), List.of()));

		assertEquals("No amount overrides provided", ex.getMessage());
		verifyNoInteractions(ledgerServices, schedulesServices);
	}

	@Test
	void postScheduleWithWrongNumberOfOverridesIsRejected() {
		ValidationException ex = assertThrows(ValidationException.class,
				() -> service.postSchedule(schedule("1m"), amounts("120.00")));

		assertEquals("Override amounts counts do not match postings", ex.getMessage());
		verifyNoInteractions(ledgerServices, schedulesServices);
	}

	@Test
	void postScheduleWithUnbalancedOverridesIsRejected() {
		Schedule schedule = schedule("1m");

		ValidationException ex = assertThrows(ValidationException.class,
				() -> service.postSchedule(schedule, amounts("120.00", "-100.00")));

		assertEquals("Posting amounts do not balance", ex.getMessage());
		verifyNoInteractions(ledgerServices, schedulesServices);
		assertEquals(LocalDate.of(2026, 1, 15), schedule.ledgerEntry.getDate());
	}

	@Test
	void postScheduleWithInvalidRecurrenceIsRejected() {
		ValidationException ex = assertThrows(ValidationException.class,
				() -> service.postSchedule(schedule("0m"), amounts("120.00", "-120.00")));

		assertEquals("Schedule is not valid", ex.getMessage());
		verifyNoInteractions(ledgerServices, schedulesServices);
	}

	// ---------- reloads ----------

	@Test
	void reloadFilesDelegatesToStartupServices() throws IOException {
		service.reloadFiles();

		verify(startupServices).loadFiles();
	}

	@Test
	void reloadFilesPropagatesIOException() throws IOException {
		doThrow(new IOException("disk gone")).when(startupServices).loadFiles();

		IOException ex = assertThrows(IOException.class, () -> service.reloadFiles());
		assertEquals("disk gone", ex.getMessage());
	}

	@Test
	void reloadCommoditiesDelegatesToPriceHistoryServices() throws IOException {
		service.reloadCommodities();

		verify(sharePriceServices).reloadCommodities();
	}

	@Test
	void reloadCommoditiesPropagatesIOException() throws IOException {
		doThrow(new IOException("bad file")).when(sharePriceServices).reloadCommodities();

		assertThrows(IOException.class, () -> service.reloadCommodities());
		verifyNoInteractions(startupServices);
	}
}
