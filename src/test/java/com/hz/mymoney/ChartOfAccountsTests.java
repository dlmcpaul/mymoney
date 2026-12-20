package com.hz.mymoney;

import com.hz.mymoney.data.models.coa.ChartOfAccounts;
import com.hz.mymoney.data.models.ledger.Ledger;
import com.hz.mymoney.data.services.LedgerServices;
import com.hz.mymoney.utilities.LedgerHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ChartOfAccountsTests {
	private LedgerServices ledgerServices;

	@BeforeEach
	void setUp() {
		ledgerServices = new LedgerServices(null);
	}

	@Test
	void testSimpleMappingOfEntry() {
		String simpleLedgerEntry =
"""
2016/1/1 set opening balance
	assets:checking       $500.00
    equity:opening balances
""";
		Ledger ledger = LedgerHelper.parseStringToLedger(simpleLedgerEntry);
		ledgerServices.makeChartOfAccounts(ledger);
		ChartOfAccounts coa = ledgerServices.getCoa();

		var first = coa.findAccount("assets:checking");
		var second = coa.findAccount("equity:opening balances");

		assertTrue(first.isPresent());
		assertTrue(second.isPresent());
		assertTrue(first.get().hasMovements());
		assertTrue(second.get().hasMovements());
		assertTrue(first.get().getFirstMovement().sourceAccount().equalsIgnoreCase("equity:opening balances"));
		assertTrue(second.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:checking"));
	}

	@Test
	void testMultiLineWithSingleNegativeMappingOfAccount() {
		String multilineLedgerEntry =
				"""
				2016/1/1 Overseas Book Purchase
					expenses:books   $450.00
					expenses:fee     $50.00
					assets:bank     -$500.00
				""";
		Ledger ledger = LedgerHelper.parseStringToLedger(multilineLedgerEntry);
		ledgerServices.makeChartOfAccounts(ledger);
		ChartOfAccounts coa = ledgerServices.getCoa();

		var first = coa.findAccount("expenses:books");
		var second = coa.findAccount("expenses:fee");
		var third = coa.findAccount("assets:bank");

		assertTrue(first.isPresent());
		assertTrue(second.isPresent());
		assertTrue(third.isPresent());
		assertTrue(first.get().hasMovements());
		assertTrue(second.get().hasMovements());
		assertTrue(third.get().hasMovements());
		assertTrue(first.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:bank"));
		assertTrue(second.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:bank"));
		assertTrue(third.get().getFirstMovement().sourceAccount().equalsIgnoreCase("expenses:books"));
	}

	@Test
	void testMultiLineWithSinglePositiveMappingOfAccount() {
		String multilineLedgerEntry =
				"""
				2016/1/1 Salary without splits
					income:salary   -$4000.00
					income:super    -$1000.00
					assets:bank     $5000.00
				""";
		Ledger ledger = LedgerHelper.parseStringToLedger(multilineLedgerEntry);
		ledgerServices.makeChartOfAccounts(ledger);
		ChartOfAccounts coa = ledgerServices.getCoa();

		var first = coa.findAccount("income:salary");
		var second = coa.findAccount("income:super");
		var third = coa.findAccount("assets:bank");

		assertTrue(first.isPresent());
		assertTrue(second.isPresent());
		assertTrue(third.isPresent());
		assertTrue(first.get().hasMovements());
		assertTrue(second.get().hasMovements());
		assertTrue(third.get().hasMovements());
		assertTrue(first.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:bank"));
		assertTrue(second.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:bank"));
		assertTrue(third.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:salary"));
	}

	@Test
	void testMultiLineWithAllMatchingMappingOfAccount() {
		String multilineLedgerEntry =
				"""
				2016/1/1 Salary with splits
					income:salary   -$4000.00
					income:super    -$1000.00
					assets:super    $1000.00
					assets:bank     $4000.00
				""";
		Ledger ledger = LedgerHelper.parseStringToLedger(multilineLedgerEntry);
		ledgerServices.makeChartOfAccounts(ledger);
		ChartOfAccounts coa = ledgerServices.getCoa();

		var first = coa.findAccount("income:salary");
		var second = coa.findAccount("income:super");
		var third = coa.findAccount("assets:super");
		var fourth = coa.findAccount("assets:bank");

		assertTrue(first.isPresent());
		assertTrue(second.isPresent());
		assertTrue(third.isPresent());
		assertTrue(fourth.isPresent());
		assertTrue(first.get().hasMovements());
		assertTrue(second.get().hasMovements());
		assertTrue(third.get().hasMovements());
		assertTrue(fourth.get().hasMovements());
		assertTrue(first.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:bank"));
		assertTrue(second.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:super"));
		assertTrue(third.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:super"));
		assertTrue(fourth.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:salary"));
	}

	@Test
	void testMultiLineWithSomeMatchingMappingOfAccount() {
		String multilineLedgerEntry =
				"""
				2016/1/1 Salary with splits
					income:salary   -$4000.00
					income:super    -$1000.00
					expenses:tax     $500.00
					assets:super    $1000.00
					assets:bank     $3500.00
				""";
		Ledger ledger = LedgerHelper.parseStringToLedger(multilineLedgerEntry);
		ledgerServices.makeChartOfAccounts(ledger);
		ChartOfAccounts coa = ledgerServices.getCoa();

		var first = coa.findAccount("income:salary");
		var second = coa.findAccount("income:super");
		var third = coa.findAccount("expenses:tax");
		var fourth = coa.findAccount("assets:super");
		var fifth = coa.findAccount("assets:bank");

		assertTrue(first.isPresent());
		assertTrue(second.isPresent());
		assertTrue(third.isPresent());
		assertTrue(fourth.isPresent());
		assertTrue(fifth.isPresent());
		assertTrue(first.get().hasMovements());
		assertTrue(second.get().hasMovements());
		assertTrue(third.get().hasMovements());
		assertTrue(fourth.get().hasMovements());
		assertTrue(fifth.get().hasMovements());
		assertTrue(first.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:bank"));
		assertTrue(second.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:super"));
		assertTrue(third.get().getFirstMovement().sourceAccount().equalsIgnoreCase("assets:bank"));
		assertTrue(fourth.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:super"));
		assertTrue(fifth.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:salary"));
	}

	@Test
	void testMultiLineWithNoMatchingMappingOfAccount() {
		String multilineLedgerEntry =
				"""
				2026/07/15 Salary
					income:salary  -$8,705.90
					income:bonus  -$10,000.00
					assets:bank  $15,394.34  ;Salary
					expenses:tax  $2,310.00  ;Tax on Salary
					assets:super  $1,001.56  ;Super Contribution Transfer
				""";
		Ledger ledger = LedgerHelper.parseStringToLedger(multilineLedgerEntry);
		ledgerServices.makeChartOfAccounts(ledger);
		ChartOfAccounts coa = ledgerServices.getCoa();

		var first = coa.findAccount("income:salary");
		var second = coa.findAccount("income:bonus");
		var third = coa.findAccount("assets:bank");
		var fourth = coa.findAccount("expenses:tax");
		var fifth = coa.findAccount("assets:super");

		assertTrue(first.isPresent());
		assertTrue(second.isPresent());
		assertTrue(third.isPresent());
		assertTrue(fourth.isPresent());
		assertTrue(fifth.isPresent());
		assertTrue(first.get().hasMovements());
		assertTrue(second.get().hasMovements());
		assertTrue(third.get().hasMovements());
		assertTrue(fourth.get().hasMovements());
		assertTrue(fifth.get().hasMovements());
		assertTrue(first.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:bonus"));
		assertTrue(second.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:salary"));
		assertTrue(third.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:bonus"));
		assertTrue(fourth.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:bonus"));
		assertTrue(fifth.get().getFirstMovement().sourceAccount().equalsIgnoreCase("income:bonus"));
	}

}
