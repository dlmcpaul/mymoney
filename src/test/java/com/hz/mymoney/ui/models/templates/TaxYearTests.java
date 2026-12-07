package com.hz.mymoney.ui.models.templates;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.Transaction;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static com.hz.mymoney.configuration.AccountConstants.*;
import static org.junit.jupiter.api.Assertions.*;

class TaxYearTests {

	private static final LocalDate DATE = LocalDate.of(2025, 9, 1);

	private static Transaction tx(String account, String amount) {
		return new Transaction(DATE, "test", new Money(amount), account, "Assets:Bank", false, Money.ZERO);
	}

	private static TaxYear taxYear(List<Transaction> income, List<Transaction> expenses, List<Transaction> imputation,
								   List<Transaction> payg, List<Transaction> superContrib) {
		return new TaxYear(income, expenses, imputation, payg, superContrib);
	}

	private static TaxYear empty() {
		return taxYear(List.of(), List.of(), List.of(), List.of(), List.of());
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, new Money(expected).amount().compareTo(actual.amount()),
				() -> "expected " + expected + " but was " + actual.amount());
	}

	@Nested
	class EmptyYear {
		@Test
		void allAmountsAreZero() {
			TaxYear year = empty();
			assertMoney("0", year.getEarnedIncome());
			assertMoney("0", year.getInvestmentIncomeAmount());
			assertMoney("0", year.getTaxDeductionsAmount());
			assertMoney("0", year.getDonationsAmount());
			assertMoney("0", year.getSalaryTaxPaidAmount());
			assertMoney("0", year.getPAYGPaidAmount());
			assertMoney("0", year.getImputationCreditAmount());
			assertMoney("0", year.getSuperContribAmount());
		}

		@Test
		void allTransactionListsAreEmpty() {
			TaxYear year = empty();
			assertTrue(year.getEarnedIncomeTransactions().isEmpty());
			assertTrue(year.getInvestmentIncomeTransactions().isEmpty());
			assertTrue(year.getTaxDeductionTransactions().isEmpty());
			assertTrue(year.getDonationTransactions().isEmpty());
			assertTrue(year.getSalaryTaxTransactions().isEmpty());
			assertTrue(year.getPAYGTransactions().isEmpty());
			assertTrue(year.getImputationTransactions().isEmpty());
		}
	}

	@Nested
	class EarnedIncome {
		@Test
		void isSalaryLessSuperContributions() {
			TaxYear year = taxYear(
					List.of(tx(SALARY_INCOME, "-5000.00"), tx(SALARY_INCOME, "-5000.00")),
					List.of(), List.of(), List.of(),
					List.of(tx("Assets:Super", "1150.00")));
			assertMoney("8850.00", year.getEarnedIncome());
		}

		@Test
		void ignoresNonSalaryIncome() {
			TaxYear year = taxYear(
					List.of(tx(SALARY_INCOME, "-1000"), tx(INTEREST_INCOME, "-50"), tx("Income:Gifts", "-200")),
					List.of(), List.of(), List.of(), List.of());
			assertMoney("1000", year.getEarnedIncome());
			assertEquals(1, year.getEarnedIncomeTransactions().size());
		}

		@Test
		void matchesSubAccountsOfSalaryCaseInsensitively() {
			TaxYear year = taxYear(
					List.of(tx(SALARY_INCOME.toUpperCase(), "-100"), tx(SALARY_INCOME + ":Bonus", "-50")),
					List.of(), List.of(), List.of(), List.of());
			assertMoney("150", year.getEarnedIncome());
		}

		@Test
		void canBeNegativeWhenSuperExceedsSalary() {
			TaxYear year = taxYear(List.of(tx(SALARY_INCOME, "-100")), List.of(), List.of(), List.of(),
					List.of(tx("Assets:Super", "300")));
			assertMoney("-200", year.getEarnedIncome());
		}

		@Test
		void sumsBeforeTakingAbsoluteValue() {
			TaxYear year = taxYear(List.of(tx(SALARY_INCOME, "-1000"), tx(SALARY_INCOME, "200")),
					List.of(), List.of(), List.of(), List.of());
			assertMoney("800", year.getEarnedIncome());
		}
	}

	@Nested
	class InvestmentIncome {
		@Test
		void includesInterestInvestmentIncomeAndImputationCredits() {
			TaxYear year = taxYear(
					List.of(tx(INTEREST_INCOME, "-25.50"), tx(DIVIDEND_INCOME, "-700"), tx(SALARY_INCOME, "-9999")),
					List.of(),
					List.of(tx("Assets:Tax:Franking", "300")),
					List.of(), List.of());
			assertMoney("1025.50", year.getInvestmentIncomeAmount());
			assertEquals(2, year.getInvestmentIncomeTransactions().size());
		}

		@Test
		void includesAnyInvestmentSubAccount() {
			TaxYear year = taxYear(
					List.of(tx(REINVESTMENT_INCOME, "-10"), tx(INVESTMENT_INCOME + "Capital Gains", "-90")),
					List.of(), List.of(), List.of(), List.of());
			assertMoney("100", year.getInvestmentIncomeAmount());
		}

		@Test
		void listsInterestBeforeInvestmentIncome() {
			Transaction dividend = tx(DIVIDEND_INCOME, "-1");
			Transaction interest = tx(INTEREST_INCOME, "-2");
			TaxYear year = taxYear(List.of(dividend, interest), List.of(), List.of(), List.of(), List.of());
			assertEquals(List.of(interest, dividend), year.getInvestmentIncomeTransactions());
		}
	}

	@Nested
	class Expenses {
		private final TaxYear year = taxYear(
				List.of(),
				List.of(
						tx(TAX_DEDUCTIONS + ":Work Related", "120.00"),
						tx(TAX_DEDUCTIONS + ":Tax Agent", "250.00"),
						tx(DONATIONS, "75.00"),
						tx(EMPLOYMENT_TAXES, "1500.00"),
						tx("Expenses:Groceries", "400.00")),
				List.of(), List.of(), List.of());

		@Test
		void taxDeductions() {
			assertMoney("370.00", year.getTaxDeductionsAmount());
			assertEquals(2, year.getTaxDeductionTransactions().size());
		}

		@Test
		void donations() {
			assertMoney("75.00", year.getDonationsAmount());
			assertEquals(1, year.getDonationTransactions().size());
		}

		@Test
		void salaryTaxPaid() {
			assertMoney("1500.00", year.getSalaryTaxPaidAmount());
			assertEquals(1, year.getSalaryTaxTransactions().size());
		}

		@Test
		void incomeAccountsAreNotCountedAsExpenses() {
			TaxYear incomeOnly = taxYear(List.of(tx(DONATIONS, "10")), List.of(), List.of(), List.of(), List.of());
			assertMoney("0", incomeOnly.getDonationsAmount());
		}
	}

	@Nested
	class TaxPaidAndCredits {
		@Test
		void paygIsAbsoluteSumOfAllPaygTransactions() {
			TaxYear year = taxYear(List.of(), List.of(), List.of(),
					List.of(tx("Expenses:Tax:PAYG", "-400"), tx("Expenses:Tax:PAYG", "-100")), List.of());
			assertMoney("500", year.getPAYGPaidAmount());
			assertEquals(2, year.getPAYGTransactions().size());
		}

		@Test
		void imputationCreditsAreAbsoluteSum() {
			TaxYear year = taxYear(List.of(), List.of(),
					List.of(tx("Assets:Tax:Franking", "-12.34"), tx("Assets:Tax:Franking", "-0.66")),
					List.of(), List.of());
			assertMoney("13.00", year.getImputationCreditAmount());
			assertEquals(2, year.getImputationTransactions().size());
		}

		@Test
		void superContributionsAreAbsoluteSum() {
			TaxYear year = taxYear(List.of(), List.of(), List.of(), List.of(),
					List.of(tx("Assets:Super", "1000"), tx("Assets:Super", "500")));
			assertMoney("1500", year.getSuperContribAmount());
		}
	}

	@Nested
	class Rounding {
		@Test
		void sumsRoundHalfUpToTwoDecimals() {
			TaxYear year = taxYear(List.of(), List.of(tx(DONATIONS, "10.005")), List.of(), List.of(), List.of());
			Money donations = year.getDonationsAmount();
			assertMoney("10.01", donations);
			assertEquals(2, donations.amount().scale());
		}

		@Test
		void roundsTheTotalNotEachTransaction() {
			TaxYear year = taxYear(List.of(), List.of(tx(DONATIONS, "0.004"), tx(DONATIONS, "0.004")),
					List.of(), List.of(), List.of());
			assertMoney("0.01", year.getDonationsAmount());
		}
	}

	@Nested
	class DefensiveCopies {
		@Test
		void laterChangesToInputListsDoNotAffectTheTaxYear() {
			List<Transaction> income = new ArrayList<>(List.of(tx(SALARY_INCOME, "-100")));
			List<Transaction> payg = new ArrayList<>(List.of(tx("Expenses:Tax:PAYG", "-10")));
			TaxYear year = taxYear(income, List.of(), List.of(), payg, List.of());
			income.add(tx(SALARY_INCOME, "-900"));
			payg.clear();
			assertMoney("100", year.getEarnedIncome());
			assertMoney("10", year.getPAYGPaidAmount());
		}

		@Test
		void filteredListsAreModifiableCopies() {
			TaxYear year = taxYear(List.of(tx(SALARY_INCOME, "-100")), List.of(), List.of(), List.of(), List.of());
			year.getEarnedIncomeTransactions().clear();
			assertEquals(1, year.getEarnedIncomeTransactions().size());
		}
	}
}
