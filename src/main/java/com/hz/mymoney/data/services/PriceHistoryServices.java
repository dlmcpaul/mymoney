package com.hz.mymoney.data.services;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.InvestmentHistory;
import com.hz.mymoney.data.models.coa.InvestmentHistoryEntry;
import com.hz.mymoney.data.utilities.DateParser;
import com.hz.mymoney.data.utilities.MoneyParser;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.NonNull;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Log4j2
public class PriceHistoryServices {
	protected static final String LEDGER_HISTORY_FILE = "commodities";
	protected static final String QUICKEN_HISTORY_FILE = "quicken";
	protected static final String DEMO_HISTORY_FILE = "demo";

	private static final Pattern whitespace = Pattern.compile("\\s+");
	private static final Pattern single_space = Pattern.compile("\\s");

	private String historyType;
	private String historyFileName;
	private boolean loadSuccess;
	private FileTime lastModified;

	private final ResourceLoader resourceLoader;

	@Getter
	private InvestmentHistory investmentHistory;

	public Money getInvestmentValue(String code, LocalDate asAt) {
		return investmentHistory.getInvestmentValue(code, asAt);
	}

	public Money getPreviousInvestmentValue(String code, LocalDate asAt) {
		return investmentHistory.getPreviousInvestmentValue(code, asAt);
	}

	public void startUp(String historyType, String historyFileName) {
		this.historyType = historyType;
		this.historyFileName = historyFileName;

		lastModified = null;
	}

	// For when Journals contain Price History entries
	public void updateFromJournal(String line) {
		if (!parseLedgerLine(investmentHistory.commodityMap(), line)) {
			log.warn("Ignoring invalid price line in journal: '{}'", line);
		}
	}

	// To include BUY/SELL entries from the journal
	public void updateFromJournal(LocalDate effective, String code, Money price) {
		addEntry(investmentHistory.commodityMap(), code, effective, price);
	}

	public void reloadCommodities() {
		if (historyFileName != null) {
			loadSuccess = false;

			switch (historyType) {
				case DEMO_HISTORY_FILE -> {
					// Don't reload test data
					if (investmentHistory == null || investmentHistory.commodityMap().isEmpty()) {
						loadCommoditiesFromArgs();
					}
				}
				case LEDGER_HISTORY_FILE -> loadCommoditiesFromArgs();
				case QUICKEN_HISTORY_FILE -> loadCommoditiesFromQuickenFile();
				default -> throw new IllegalStateException("Unexpected value: " + historyType);
			}
			if (investmentHistory == null) {
				investmentHistory = new InvestmentHistory(new HashMap<>());
			}
			if (loadSuccess) {
				switch (historyType) {
					case DEMO_HISTORY_FILE ->
							log.info("Successfully loaded {} Commodities from TEST file {}", investmentHistory.commodityMap().size(), historyFileName);
					case QUICKEN_HISTORY_FILE ->
							log.info("Successfully loaded {} Commodities from Quicken file {}", investmentHistory.commodityMap().size(), historyFileName);
					case LEDGER_HISTORY_FILE ->
							log.info("Successfully loaded {} Commodities from PTA file {}", investmentHistory.commodityMap().size(), historyFileName);
					default -> throw new IllegalStateException("Unexpected value: " + historyType);
				}
			}
		} else {
			investmentHistory = new InvestmentHistory(new HashMap<>());
		}
	}

	@FunctionalInterface
	private interface LineParser {
		// Returns false when the line looks like a price entry but can't be parsed
		boolean parse(Map<String, SortedSet<InvestmentHistoryEntry>> entries, String line);
	}

	// Exported Quicken commodities file format
	// Basic CSV with format of Code, Value, date (dd/MM/yy)
	// VDHG, 74, 16/4/26
	private void loadCommoditiesFromQuickenFile() {
		loadFromFile("Quicken", this::parseQuickenLine);
	}

	// Ledger Commodities file format
	private void loadCommoditiesFromArgs() {
		if (historyFileName.startsWith("classpath:")) {
			try (InputStream inputStream = resourceLoader.getResource(historyFileName).getInputStream()) {
				investmentHistory = new InvestmentHistory(readEntries(inputStream, this::parseLedgerLine));
				loadSuccess = true;
			} catch (IOException e) {
				log.error("Unable to load Commodities from {}", historyFileName, e);
			}
		} else {
			loadFromFile("PTA", this::parseLedgerLine);
		}
	}

	// On any failure the previously loaded history is kept, and the file is retried on the next reload
	private void loadFromFile(String fileKind, LineParser parser) {
		Path path = Path.of(historyFileName);
		if (Files.isReadable(path) == false) {
			log.error("Unable to load {} Commodities from file {}", fileKind, historyFileName);
			return;
		}
		try {
			FileTime modified = Files.getLastModifiedTime(path);
			if (lastModified != null && lastModified.compareTo(modified) == 0) {
				return;
			}
			try (InputStream inputStream = Files.newInputStream(path)) {
				investmentHistory = new InvestmentHistory(readEntries(inputStream, parser));
			}
			lastModified = modified;
			loadSuccess = true;
		} catch (IOException e) {
			log.error("Unable to load {} Commodities from file {}", fileKind, historyFileName, e);
		}
	}

	private Map<String, SortedSet<InvestmentHistoryEntry>> readEntries(InputStream inputStream, LineParser parser) throws IOException {
		Map<String, SortedSet<InvestmentHistoryEntry>> entries = new HashMap<>();
		BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
		int lineNumber = 0;
		int skipped = 0;
		String line;
		while ((line = reader.readLine()) != null) {
			lineNumber++;
			if (parser.parse(entries, line) == false) {
				skipped++;
				log.warn("Skipping invalid price on line {} of {}: '{}'", lineNumber, historyFileName, line);
			}
		}
		if (skipped > 0) {
			log.warn("Skipped {} invalid price lines in {}", skipped, historyFileName);
		}
		return entries;
	}

	// Parse as P 2025-01-01 NSC 150.25 USD
	// P date commodity value currency
	private boolean parseLedgerLine(Map<String, SortedSet<InvestmentHistoryEntry>> entries, String line) {
		String[] tokens = whitespace.split(line);
		if (tokens[0].equals("P") == false) {
			return true;
		}
		if (tokens.length < 4) {
			return false;
		}
		try {
			addEntry(entries, tokens[2], DateParser.parseDate(tokens[1]), parseBigDecimal(tokens[3]));
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	// The code is before the first comma and the date after the last, so values like $1,234.50 keep their comma
	private boolean parseQuickenLine(Map<String, SortedSet<InvestmentHistoryEntry>> entries, String line) {
		if (line.isBlank()) {
			return true;
		}
		int firstComma = line.indexOf(',');
		int lastComma = line.lastIndexOf(',');
		if (firstComma < 0 || firstComma == lastComma) {
			return false;
		}
		String code = line.substring(0, firstComma).strip();
		String value = line.substring(firstComma + 1, lastComma).strip();
		String date = line.substring(lastComma + 1).strip();
		if (code.isEmpty() || value.isEmpty()) {
			return false;
		}
		try {
			addEntry(entries, code, DateParser.parseQuickenDate(date), parseBigDecimal(value));
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	private Money parseBigDecimal(String value) {
		if (MoneyParser.hasCurrencySymbol(value)) {
			return MoneyParser.parseMoney(value);
		}
		return new Money(new BigDecimal(value));
	}

	private void addEntry(Map<String, SortedSet<InvestmentHistoryEntry>> entries, String commodityCode, LocalDate asAt, Money value) {
		entries.computeIfAbsent(commodityCode, k -> new TreeSet<>());
		entries.get(commodityCode).add(new InvestmentHistoryEntry(asAt, value));
	}

}
