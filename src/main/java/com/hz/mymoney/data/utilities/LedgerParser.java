package com.hz.mymoney.data.utilities;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.ledger.*;
import com.hz.mymoney.exceptions.FileLoadFailedException;
import com.hz.mymoney.exceptions.UnexpectedDataException;
import lombok.extern.log4j.Log4j2;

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
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import static java.nio.file.Files.newBufferedReader;

@Log4j2
public class LedgerParser {

	private static final Pattern INDENTED = Pattern.compile("^[ \\t]+\\S");
	private static final Pattern ONE_OR_MORE_SPACES = Pattern.compile("(\\s+)");
	private static final Pattern STANDARD_SEPARATOR = Pattern.compile("(\\t| {2,})+");
	private static final Pattern STANDARD_DIRECTIVE = Pattern.compile("^(account|alias|apply|assert|bucket|capture|check|comment|commodity|define|end comment|expr|fixed|include|payee|tag|test|year|i|o|b|h)\\s.*");
	// Beancount directives name an account straight after the keyword, e.g. "2024-01-01 open Assets:Cash"; descriptions like "opening balance" do not
	private static final Pattern BEANCOUNT_DIRECTIVE = Pattern.compile("^(\\d{4}[/-]\\d{1,2}[/-]\\d{1,2})\\s+(open|close)\\s+[^\\s:]+:\\S*.*");
	private static final Pattern LINE_STARTS_WITH_DATE = Pattern.compile("^(\\d{4}[/-]\\d{1,2}[/-]\\d{1,2})(\\s.*)?$");
	private static final Pattern WHITESPACE = Pattern.compile("\\s+");
	private static final Pattern PRICE_LINE = Pattern.compile("^P\\s\\d{4}[/-]\\d{1,2}[/-]\\d{1,2}\\s.*");

	public enum LedgerEntryState {
		UNKNOWN,
		BLOCK_COMMENT_START,
		BLOCK_COMMENT_END,
		LEDGER_START_ENTRY,
		COMMENT_ENTRY,
		PRICE_ENTRY,
		CASH_POSTING,
		FUND_POSTING,
		SHARE_POSTING,
		SHARE_RESET_POSTING,
		REMAINDER_POSTING,
		COMMENT_POSTING
	}

	private LedgerEntryState currentState = LedgerEntryState.UNKNOWN;

	public Ledger loadLedger(InputStream inputStream) {
		try (BufferedReader br = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
			return loadLedger("Stream", FileTime.from(LocalDateTime.now(ZoneId.systemDefault()).toInstant(ZoneOffset.UTC)), br);
		} catch (IOException e) {
			log.error(e.getMessage(), e);
			throw new FileLoadFailedException(e.getMessage(), e);
		}
	}

	public Ledger loadLedger(Path path) {
		try (BufferedReader br = newBufferedReader(path, StandardCharsets.UTF_8)) {
			return loadLedger(path.toString(), Files.getLastModifiedTime(path), br);
		} catch (IOException e) {
			log.error(e.getMessage(), e);
			throw new FileLoadFailedException(e.getMessage(), e);
		}
	}

	private Ledger loadLedger(String filename, FileTime lastModified, BufferedReader br) throws IOException {
		Ledger ledger = new Ledger(filename, lastModified);
		try {
			readLedgerEntries(ledger, br);
		} catch (IOException e) {
			throw e;
		} catch (Exception e) {
			ledger.addErrorCount();
			throw e;
		}
		return ledger;
	}

	private void readLedgerEntries(Ledger ledger, BufferedReader br) throws IOException {
		String line;
		int lineNo = 0;
		currentState = LedgerEntryState.UNKNOWN;
		LedgerEntry ledgerEntry = null;
		while ((line = br.readLine()) != null) {
			lineNo++;
			try {
				switch (scanLine(line, ledgerEntry)) {
					case LEDGER_START_ENTRY -> {
						addLedgerEntry(ledger, ledgerEntry);
						ledgerEntry = newLedgerEntry(line);
					}
					case PRICE_ENTRY -> {
						addLedgerEntry(ledger, ledgerEntry);
						ledgerEntry = null;
						addPriceEntry(ledger, line);
					}
					case CASH_POSTING -> addPosting(ledgerEntry, parseCashPosting(line));
					case FUND_POSTING -> addPosting(ledgerEntry, parseFundPosting(line));
					case SHARE_POSTING -> addPosting(ledgerEntry, parseSharePosting(line));
					case SHARE_RESET_POSTING -> addPosting(ledgerEntry, parseShareResetPosting(line));
					case REMAINDER_POSTING -> addRemainderPosting(ledgerEntry, line);
					case COMMENT_POSTING -> addRawPosting(ledgerEntry, line);
					case UNKNOWN, COMMENT_ENTRY, BLOCK_COMMENT_START -> {  // Close off ledger entry and write raw
						addLedgerEntry(ledger, ledgerEntry);
						ledgerEntry = null;
						ledger.add(new RawEntry(line));
					}
					case BLOCK_COMMENT_END -> ledger.add(new RawEntry(line));
				}
			} catch (RuntimeException e) {
				// Drop the entry this line belongs to, keep the line, and carry on with the rest of the file
				log.error("Error parsing line {} [{}], skipping its entry: {}", lineNo, line, e.getMessage());
				ledger.addErrorCount();
				ledgerEntry = null;
				ledger.add(new RawEntry(line));
			}
		}
		addLedgerEntry(ledger, ledgerEntry);
		if (currentState == LedgerEntryState.BLOCK_COMMENT_START) {
			log.warn("Block comment in {} is never closed with 'end comment'", ledger.getLedgerFileName());
			currentState = LedgerEntryState.UNKNOWN;
		}
	}

	private void addRemainderPosting(LedgerEntry ledgerEntry, String line) {
		if (ledgerEntry == null) {
			throw new UnexpectedDataException("Cash remainder posting has no header");
		}
		addPosting(ledgerEntry, parseRemainderPosting(line, ledgerEntry.getRemainingBalance()));
	}

	private void addPosting(LedgerEntry ledgerEntry, IPosting posting) {
		if (ledgerEntry == null) {
			throw new UnexpectedDataException("Cash remainder posting has no header");
		}
		ledgerEntry.getPostings().add(posting);
	}

	private void addLedgerEntry(Ledger ledger, LedgerEntry ledgerEntry) {
		if (ledgerEntry != null) {
			if (ledgerEntry.isBalanced()) {
				ledger.add(ledgerEntry);
			} else {
				ledger.addErrorCount();
				log.error("Ledger Entry is not balanced {}", ledgerEntry);
			}
		}
	}

	private void addPriceEntry(Ledger ledger, String line) {
		ledger.add(new PriceEntry(line));
	}

	public LedgerEntry newLedgerEntry(String line) {
		String[] dateAndRest = WHITESPACE.split(line.trim(), 2);
		LocalDate date = DateParser.parseDate(dateAndRest[0]);
		String remaining = dateAndRest.length > 1 ? dateAndRest[1].trim() : "";
		String status = null;
		String description;
		String note = null;

		if (remaining.startsWith("*") || remaining.startsWith("!")) {
			status = remaining.substring(0, 1);
			remaining = remaining.substring(1);
		}

		if (remaining.contains(";")) {
			description = remaining.substring(0, remaining.indexOf(";")).trim();
			note = remaining.substring(remaining.indexOf(";") + 1).trim();
		} else {
			description = remaining.trim();
		}

		return new LedgerEntry(date, status, description, note, new ArrayList<>());
	}

	private void addRawPosting(LedgerEntry ledgerEntry, String line) {
		if (ledgerEntry == null) {
			throw new UnexpectedDataException("Comment posting has no header");
		}
		ledgerEntry.getPostings().add(new RawPosting(line));
	}

	public IPosting parseCashPosting(String line) {
		// Account  Amount [Currency]
		List<String> tokens = tokenize(line);
		String account = tokens.getFirst().trim();
		String amount = tokens.getLast().trim();

		if (amount.isEmpty()) {
			log.warn("For cash line '{}' amount needs to be calculated", line);
		}

		return new Posting(account, MoneyParser.parseMoney(amount), getNote(line));
	}

	public IPosting parseRemainderPosting(String line, Money remainder) {
		String account = tokenize(line).getFirst().trim();

		return new Posting(account, remainder, getNote(line));
	}

	public IPosting parseSharePosting(String line) {
		String account = tokenize(line).getFirst().trim();
		String amount;
		String code;
		String price;
		String note = getNote(line);
		String lineWithoutNote = note == null ? line : line.substring(0, line.lastIndexOf(note) - 1);

		boolean hasPrice = lineWithoutNote.contains("@");
		boolean hasTotalCost = lineWithoutNote.contains("@@");

		if (tokenize(lineWithoutNote).size() == 3 && tokenize(lineWithoutNote).get(2).trim().contains("@")) {
			// Follows the defined convention of 2 spaces between Account, Amount and Share Definition
			// Account  Amount  code @ Price currency
			// OR
			// Account  Amount  code @@ TotalCost currency
			amount = tokenize(lineWithoutNote).get(1).trim();
			String shares = tokenize(lineWithoutNote).get(2).trim();
			code = shares.split(" ")[0];
			if (shares.split(" ").length > 3) {
				price = shares.split(" ")[2] + " " + shares.split(" ")[3];
			} else {
				price = shares.split(" ")[2];
			}
		} else {
			String misformed = lineWithoutNote.trim().substring(account.length()+1).trim();
			List<String> tokens = joinCurrencySymbols(ONE_OR_MORE_SPACES.split(misformed));
			amount = tokens.getFirst();
			code = tokens.get(1);
			if (tokens.size() == 2) {
				price = "0.00";
			} else if (tokens.size() < 5) {
				price = tokens.get(3);
			} else {
				price = tokens.get(3) + " " + tokens.get(4);
			}
		}

		if (hasTotalCost) {
			return new SharePosting(account, new BigDecimal(amount), code, MoneyParser.parseMoney(price), note);
		} else if (hasPrice) {
			return new SharePosting(account, new BigDecimal(amount), MoneyParser.parseMoney(price), code, note);
		}
		return new SharePosting(account, new BigDecimal(amount), Money.ZERO, code, note);
	}

	public IPosting parseShareResetPosting(String line) {
		String account = tokenize(line).getFirst().trim();
		String amount = tokenize(line).get(2).trim();
		String shareCode = tokenize(line).getLast().trim();

		return new SharePosting(account, new BigDecimal(amount), Money.ZERO, shareCode, true, getNote(line));
	}

	public IPosting parseFundPosting(String line) {
		String account = tokenize(line).getFirst().trim();
		String amount = tokenize(line).getLast().trim();

		if (amount.isEmpty()) {
			log.warn("For fund line '{}' amount needs to be calculated", line);
		}

		return new FundPosting(account, MoneyParser.parseMoney(amount), getNote(line));
	}

	public LedgerEntryState scanLine(String line, LedgerEntry current) {

		if (currentState.equals(LedgerEntryState.BLOCK_COMMENT_START)) {
			if (line.equalsIgnoreCase("end comment")) {
				currentState = LedgerEntryState.UNKNOWN;
				return LedgerEntryState.BLOCK_COMMENT_END;
			}
			return LedgerEntryState.BLOCK_COMMENT_START;
		} else if (line.equalsIgnoreCase("comment")) {
			currentState = LedgerEntryState.BLOCK_COMMENT_START;
			return LedgerEntryState.BLOCK_COMMENT_START;
		}

		if (isIndented(line) && current != null) {
			return scanIndentLine(line);
		} else if (line.isBlank() || isCommentLine(line)) {
			return LedgerEntryState.COMMENT_ENTRY;
		} else if (isPriceEntry(line)) {
			return LedgerEntryState.PRICE_ENTRY;
		} else if (isDirective(line)) {
			return LedgerEntryState.UNKNOWN;
		} else if (isLedgerEntryStart(line)) {
			return LedgerEntryState.LEDGER_START_ENTRY;
		}

		return LedgerEntryState.UNKNOWN;
	}

	private LedgerEntryState scanIndentLine(String line) {
		// Cannot be a ledger start, command line or price line
		if (line.trim().startsWith(";")) {
			return LedgerEntryState.COMMENT_POSTING;
		}
		// Remove any comments for parsing
		if (line.contains(";")) {
			line = line.substring(0, line.indexOf(";"));
		}
		if (line.contains("@")) {
			return LedgerEntryState.SHARE_POSTING;
		} else if (line.contains(":Fund:")) {
			// Quirk for my files
			return LedgerEntryState.FUND_POSTING;
		} else if (countTokens(line) == 1) {
			return LedgerEntryState.REMAINDER_POSTING;
		} else if (countTokens(line) == 2) {
			return LedgerEntryState.CASH_POSTING;
		} else if (countTokens(line) == 3) {
			return LedgerEntryState.SHARE_POSTING;
		} else if (countTokens(line) == 4) {
			return LedgerEntryState.SHARE_RESET_POSTING;
		}

		return LedgerEntryState.UNKNOWN;
	}

	private boolean isDirective(String line) {
		return BEANCOUNT_DIRECTIVE.matcher(line).find() || STANDARD_DIRECTIVE.matcher(line).find();
	}

	// test for date at start of line - line starts with yyyy/MM/dd or yyyy-MM-dd
	private boolean isLedgerEntryStart(String line) {
		return LINE_STARTS_WITH_DATE.matcher(line).find();
	}

	// test for a indented line
	private boolean isIndented(String line) {
		return INDENTED.matcher(line).find();
	}

	// test for a price line entry
	private boolean isPriceEntry(String line) {
		return PRICE_LINE.matcher(line).find();
	}

	private boolean isCommentLine(String line) {
		return line.startsWith(";")
				|| line.startsWith("#")
				|| line.startsWith("*")
				|| line.startsWith("%")
				|| line.startsWith("|");
	}

	private String getNote(String line) {
		if (line.contains(";")) {
			return line.substring(line.indexOf(";") + 1).trim();
		}
		return null;
	}

	private List<String> tokenize(String line) {
		// Remove anything after ; will handle that separately
		if (line.contains(";")) {
			line = line.substring(0, line.indexOf(";"));
		}
		// trim
		line = line.trim();

		// split into entries with tab or 2+ spaces as delimiter
		return joinCurrencySymbols(STANDARD_SEPARATOR.split(line));
	}

	// Removes empty tokens and attaches a standalone currency symbol to the amount after it, so "$  10" reads as "$10"
	private List<String> joinCurrencySymbols(String[] rawTokens) {
		List<String> tokens = new ArrayList<>();
		String pendingSymbol = "";
		for (String raw : rawTokens) {
			String token = raw.trim();
			if (token.isEmpty()) {
				continue;
			}
			if (token.equals(Money.DOLLAR_SYMBOL) || token.equals(Money.EURO_SYMBOL)) {
				pendingSymbol = token;
				continue;
			}
			tokens.add(pendingSymbol + token);
			pendingSymbol = "";
		}
		return tokens;
	}

	private int countTokens(String line) {
		return tokenize(line).size();
	}

}
