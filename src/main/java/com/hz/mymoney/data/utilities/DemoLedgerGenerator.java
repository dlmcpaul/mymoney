package com.hz.mymoney.data.utilities;

import com.hz.mymoney.data.models.ledger.Ledger;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * Builds a random but balanced ledger covering the last 2 years, for running the app without a ledger file.
 * Account names and the VDHG share code need to match the demo schedule file and demo commodity file.
 */
@Component
public class DemoLedgerGenerator {
	static final String CHECKING = "Assets:Cash:Checking";
	static final String SAVINGS = "Assets:Bank:My Bank Savings";
	static final String OFFSET = "Assets:Bank:Mortgage Offset";
	static final String PROPERTY = "Assets:Property:1 Cross Street";
	static final String SUPER = "Assets:Superannuation:My Super Fund";
	static final String BROKER = "Assets:Broker:Schwabb";
	static final String SHARES = "Assets:Shares:VDHG";
	static final String SHARE_CODE = "VDHG";
	static final String CARD = "Liabilities:Credit Card:My Bank Visa";
	static final String MORTGAGE = "Liabilities:Mortgage:House Mortgage";

	private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM/dd");
	private static final List<String> GROCERY_STORES = List.of("Grocery Store", "Supermarket", "Farmers Market", "Butcher");

	private record Draft(LocalDate date, String description, List<String> lines, long cardCharge) {
	}

	private final RandomGenerator random;
	private final Clock clock;

	public DemoLedgerGenerator() {
		this(new Random(), Clock.systemDefaultZone());
	}

	public DemoLedgerGenerator(RandomGenerator random, Clock clock) {
		this.random = random;
		this.clock = clock;
	}

	public Ledger generate() {
		String text = generateText(LocalDate.now(clock));
		return new LedgerParser().loadLedger(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
	}

	public String generateText(LocalDate endDate) {
		LocalDate start = endDate.minusMonths(24).withDayOfMonth(1);
		List<Draft> drafts = new ArrayList<>();

		addOpeningBalances(drafts, start);
		addSalaries(drafts, start, endDate);
		addMonthly(drafts, start, endDate);
		addWeekly(drafts, start, endDate);
		addCardPayments(drafts, start, endDate);

		StringBuilder text = new StringBuilder();
		drafts.stream()
				.filter(d -> !d.date().isAfter(endDate))
				.sorted(Comparator.comparing(Draft::date))
				.forEach(d -> {
					text.append(DATE_FORMAT.format(d.date())).append(' ').append(d.description()).append('\n');
					d.lines().forEach(line -> text.append("  ").append(line).append('\n'));
				});
		return text.toString();
	}

	private void addOpeningBalances(List<Draft> drafts, LocalDate start) {
		long mortgage = dollars(250_000, 450_000);
		long cardBalance = between(50_000, 300_000);

		transfer(drafts, start, "Checking Opening balance", CHECKING, "Equity:Opening Balances:Cash", dollars(500, 2_000));
		transfer(drafts, start, "Savings Opening balance", SAVINGS, "Equity:Opening Balances:Bank", dollars(5_000, 20_000));
		transfer(drafts, start, "Offset Opening balance", OFFSET, "Equity:Opening Balances:Bank", dollars(2_000, 8_000));
		transfer(drafts, start, "Mortgage Opening balance", "Equity:Property:Mortgage:1 Cross Street", MORTGAGE, mortgage);
		transfer(drafts, start, "Property Opening Balance", PROPERTY, "Equity:Property:Purchased:1 Cross Street", mortgage + dollars(100_000, 300_000));
		drafts.add(new Draft(start, "Credit Card Opening balance",
				List.of(posting("Equity:Opening Liability:Credit Card", cardBalance), posting(CARD, -cardBalance)), cardBalance));
		transfer(drafts, start, "My Super Opening balance", SUPER, "Equity:Opening Balances:Superannuation", dollars(20_000, 80_000));
	}

	private void addSalaries(List<Draft> drafts, LocalDate start, LocalDate end) {
		long gross = between(300_000, 450_000);
		long tax = gross / 4;
		long superContribution = gross * 115 / 1_000;
		long net = gross - tax - superContribution;

		for (LocalDate date = start.plusDays(random.nextInt(14)); !date.isAfter(end); date = date.plusDays(14)) {
			drafts.add(new Draft(date, "Salary", List.of(
					posting("Income:Employment:Salary", -gross),
					posting(SAVINGS, net) + "  ;Salary Paid",
					posting("Expenses:Employment:Taxes On Salary", tax) + "  ;Tax on Salary",
					posting(SUPER, superContribution) + "  ;Super Contribution Transfer"), 0));
		}
	}

	private void addMonthly(List<Draft> drafts, LocalDate start, LocalDate end) {
		long repayment = dollars(1_500, 2_500);
		long offsetTopUp = repayment + dollars(2, 6) * 100;
		long internet = between(8_900, 12_000);
		long cleaner = dollars(200, 260);
		long insurance = between(25_000, 40_000);
		int sharesHeld = 0;

		int index = 0;
		for (LocalDate month = start; !month.isAfter(end); month = month.plusMonths(1), index++) {
			cardCharge(drafts, month, "Netflix", "Expenses:Cash:Entertain", 2_099);
			cardCharge(drafts, month.withDayOfMonth(20), "Amazon Prime", "Expenses:Cash:Household", 299);
			transfer(drafts, month, "Home Loan Payment", MORTGAGE, OFFSET, repayment);
			transfer(drafts, month.withDayOfMonth(3), "Cleaner", "Expenses:Cash:Household", SAVINGS, cleaner);
			transfer(drafts, month.withDayOfMonth(6), "Internet + Phone Bill", "Expenses:Cash:Phone-Internet", SAVINGS, internet);
			transfer(drafts, month.withDayOfMonth(7), "Offset Payment", OFFSET, SAVINGS, offsetTopUp);

			if (index % 3 == 0) {
				transfer(drafts, month.withDayOfMonth(3), "Medical Insurance Fund", "Expenses:Medical:Insurance", SAVINGS, insurance);
			}

			for (int i = random.nextInt(1, 4); i > 0; i--) {
				cardCharge(drafts, randomDay(month), "Hardware Store", "Expenses:Food:Household", between(1_000, 8_000));
			}
			for (int i = random.nextInt(3); i > 0; i--) {
				cardCharge(drafts, randomDay(month), "Cinema", "Expenses:Cash:Entertain", between(1_500, 9_000));
			}
			if (random.nextInt(10) < 3) {
				cardCharge(drafts, randomDay(month), "Clothing Store", "Expenses:Cash:Clothing", between(3_000, 20_000));
			}
			if (random.nextInt(10) < 2) {
				cardCharge(drafts, randomDay(month), "Book Store", "Expenses:Entertain:Books", between(1_500, 4_500));
			}

			long superReturn = between(-40_000, 80_000);
			if (superReturn != 0) {
				transfer(drafts, month.withDayOfMonth(28), "Super Fund Returns", SUPER, "Income:Superannuation:Returns", superReturn);
			}
			if (month.getMonth() == Month.JUNE) {
				transfer(drafts, month.withDayOfMonth(30), "Super Admin Fees", "Expenses:Superannuation:Fees", SUPER, between(15_000, 30_000));
			}

			if (index % 3 == 0 && sharesHeld > 0) {
				long distribution = sharesHeld * between(30, 90);
				LocalDate paid = month.withDayOfMonth(15);
				transfer(drafts, paid, "Dividends received " + SHARE_CODE, BROKER, "Income:Investment:Distribution", distribution);
				transfer(drafts, paid, "Transfer from Broker", SAVINGS, BROKER, distribution);
			}
			if (index % 3 == 1) {
				int quantity = random.nextInt(5, 26);
				long price = between(7_000, 7_600);
				drafts.add(new Draft(month.withDayOfMonth(16), "ETF purchase", List.of(
						SHARES + "  " + quantity + "  " + SHARE_CODE + " @ " + money(price),
						posting(SAVINGS, -quantity * price)), 0));
				sharesHeld += quantity;
			}
		}
	}

	private void addWeekly(List<Draft> drafts, LocalDate start, LocalDate end) {
		long lawn = dollars(30, 45);
		for (LocalDate date = start.plusDays(random.nextInt(7)); !date.isAfter(end); date = date.plusDays(7)) {
			String store = GROCERY_STORES.get(random.nextInt(GROCERY_STORES.size()));
			cardCharge(drafts, date, store, "Expenses:Food:Groceries", between(4_000, 22_000));
		}
		for (LocalDate date = start.plusDays(random.nextInt(28)); !date.isAfter(end); date = date.plusDays(28)) {
			transfer(drafts, date, "Lawn Maintenance", "Expenses:Cash:Household", SAVINGS, lawn);
		}
	}

	/** Pays off each month's card charges, including the opening balance, on the 8th of the following month. */
	private void addCardPayments(List<Draft> drafts, LocalDate start, LocalDate end) {
		for (LocalDate month = start; !month.isAfter(end); month = month.plusMonths(1)) {
			YearMonth statementMonth = YearMonth.from(month);
			LocalDate paymentDate = month.plusMonths(1).withDayOfMonth(8);
			long statement = drafts.stream()
					.filter(d -> d.cardCharge() > 0 && YearMonth.from(d.date()).equals(statementMonth))
					.mapToLong(Draft::cardCharge)
					.sum();
			if (statement > 0 && !paymentDate.isAfter(end)) {
				transfer(drafts, paymentDate, "My Bank Visa Payment", CARD, SAVINGS, statement);
			}
		}
	}

	private void transfer(List<Draft> drafts, LocalDate date, String description, String to, String from, long cents) {
		drafts.add(new Draft(date, description, List.of(posting(to, cents), posting(from, -cents)), 0));
	}

	private void cardCharge(List<Draft> drafts, LocalDate date, String description, String expense, long cents) {
		drafts.add(new Draft(date, description, List.of(posting(expense, cents), posting(CARD, -cents)), cents));
	}

	private LocalDate randomDay(LocalDate month) {
		return month.withDayOfMonth(random.nextInt(1, 29));
	}

	private long between(long minCents, long maxCents) {
		return random.nextLong(minCents, maxCents + 1);
	}

	private long dollars(long min, long max) {
		return random.nextLong(min, max + 1) * 100;
	}

	private static String posting(String account, long cents) {
		return account + "  " + money(cents);
	}

	static String money(long cents) {
		long abs = Math.abs(cents);
		return (cents < 0 ? "-$" : "$") + String.format(Locale.US, "%,d.%02d", abs / 100, abs % 100);
	}
}