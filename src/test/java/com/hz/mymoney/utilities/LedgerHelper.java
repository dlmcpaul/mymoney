package com.hz.mymoney.utilities;

import com.hz.mymoney.data.models.ledger.Ledger;
import com.hz.mymoney.data.models.ledger.LedgerEntry;
import com.hz.mymoney.data.utilities.LedgerParser;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

public class LedgerHelper {
	private LedgerHelper() {}

	public static LedgerEntry parseStringToSingleLedgerEntry(String text) {
		return parseStringToLedger(text).getOnlyLedgerEntries().getFirst();
	}

	public static Ledger parseStringToLedger(String ledgerString) {
		return new LedgerParser().loadLedger(new ByteArrayInputStream(ledgerString.getBytes(StandardCharsets.UTF_8)));
	}

	public static String ledgerToString(Ledger ledger) {
		StringBuilder builder = new StringBuilder();
		for (Object entry : ledger.getEntries()) {
			builder.append(entry.toString());
		}
		return builder.toString();
	}
}
