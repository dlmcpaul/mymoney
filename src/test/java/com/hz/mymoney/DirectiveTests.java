package com.hz.mymoney;

import com.hz.mymoney.data.models.ledger.Ledger;
import com.hz.mymoney.utilities.LedgerHelper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DirectiveTests {

	@Test
	void testBeancountDirectiveIsParsedButIgnored() {
		String line = """
				2026/10/10 open assets:cash:bank account
				""";

		Ledger ledger = LedgerHelper.parseStringToLedger(line);

		assertEquals(1, ledger.getEntries().size());
		assertEquals(0, ledger.getOnlyLedgerEntries().size());

		String written = ledger.getEntries().getFirst().toString();
		assertEquals(line, written);
	}
}
