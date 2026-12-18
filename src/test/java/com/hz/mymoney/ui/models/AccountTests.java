package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountTests {

	private static Account account(String fullName) {
		return new Account("name", fullName, "category", Money.ZERO, false, null);
	}

	private static Account accountWithNote(String note) {
		return new Account("name", "Assets:Cash:Bank", "category", Money.ZERO, false, note);
	}

	@Test
	void tokeniseSplitsOnColons() {
		assertEquals(List.of("Assets", "Cash", "Bank"), account("x").tokenise("Assets:Cash:Bank"));
	}

	@Test
	void tokeniseWithoutColonReturnsWholeString() {
		assertEquals(List.of("Assets"), account("x").tokenise("Assets"));
	}

	@Test
	void tokeniseDropsTrailingEmptyParts() {
		assertEquals(List.of("Assets", "Cash"), account("x").tokenise("Assets:Cash:"));
	}

	@Test
	void tokeniseKeepsLeadingEmptyPart() {
		assertEquals(List.of("", "Cash", "Bank"), account("x").tokenise(":Cash:Bank"));
	}

	@Test
	void tokeniseOfEmptyStringIsSingleEmptyPart() {
		assertEquals(List.of(""), account("x").tokenise(""));
	}

	@Test
	void breadcrumbRemovesFilterPrefix() {
		assertEquals(List.of("Bank"), account("Assets:Cash:Bank").breadcrumb("Assets:Cash:"));
	}

	@Test
	void breadcrumbWithEmptyFilterIsFullPath() {
		assertEquals(List.of("Assets", "Cash", "Bank"), account("Assets:Cash:Bank").breadcrumb(""));
	}

	@Test
	void breadcrumbFilterWithoutTrailingColonLeavesLeadingEmptyPart() {
		assertEquals(List.of("", "Bank"), account("Assets:Cash:Bank").breadcrumb("Assets:Cash"));
	}

	@Test
	void breadcrumbRemovesPrefixByLengthNotByMatch() {
		assertEquals(List.of("Bank"), account("Assets:Cash:Bank").breadcrumb("Liabili:Xxx:"));
	}

	@Test
	void breadcrumbFilterLongerThanNameThrows() {
		assertThrows(StringIndexOutOfBoundsException.class, () -> account("Assets").breadcrumb("Assets:Cash:"));
	}

	@Test
	void hasNoteWhenNoteHasText() {
		assertTrue(accountWithNote("Next dividend").hasNote());
	}

	@Test
	void hasNoteWhenNoteIsOnlyWhitespace() {
		assertTrue(accountWithNote(" ").hasNote());
	}

	@ParameterizedTest
	@NullAndEmptySource
	void noNoteWhenNullOrEmpty(String note) {
		assertFalse(accountWithNote(note).hasNote());
	}

	@ParameterizedTest
	@CsvSource({
			"Assets:Cash:Bank, dollar sign",
			"Liabilities:Credit:Visa, credit card",
			"Assets:Imputation:Credits, money check",
			"Assets:Investment:ABC, chartline",
			"Assets:Property:House, home",
			"Assets:Superannuation:Fund, piggy bank",
			"Assets:Fund:Managed, hand holding usd",
			"Liabilities:Mortgage:Home, landmark",
			"Assets:Other:Thing, question circle"
	})
	void threePartNamesUseSecondPart(String fullName, String icon) {
		assertEquals(icon, account(fullName).icon());
	}

	@ParameterizedTest
	@CsvSource({
			"Assets:Bank:Cash:Savings, dollar sign",
			"Assets:Broker:Investment:ABC, chartline",
			"Liabilities:Bank:Mortgage:Home, landmark",
			"Assets:Cash:Other:Savings, question circle"
	})
	void fourPartNamesUseThirdPart(String fullName, String icon) {
		assertEquals(icon, account(fullName).icon());
	}

	@Test
	void iconCategoryMatchIsCaseSensitive() {
		assertEquals("question circle", account("Assets:cash:Bank").icon());
	}

	@ParameterizedTest
	@ValueSource(strings = {"Assets", "Assets:Cash", "Assets:A:B:C:D", ""})
	void otherDepthsHaveNoIcon(String fullName) {
		assertEquals("", account(fullName).icon());
	}

	@Test
	void recordAccessorsReturnConstructorValues() {
		Money balance = new Money("12.50");
		Account account = new Account("Bank", "Assets:Cash:Bank", "Cash", balance, true, "note");
		assertEquals("Bank", account.name());
		assertEquals("Assets:Cash:Bank", account.fullName());
		assertEquals("Cash", account.category());
		assertEquals(balance, account.balance());
		assertTrue(account.isShares());
		assertEquals("note", account.note());
	}
}
