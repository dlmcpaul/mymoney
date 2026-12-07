package com.hz.mymoney.ui.models.templates;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.Account;
import com.hz.mymoney.ui.models.Transaction;
import lombok.RequiredArgsConstructor;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static com.hz.mymoney.configuration.AccountConstants.*;

@RequiredArgsConstructor
public class SingleAccountTemplateData {
	public final String accountName;
	public final Account account;
	public final List<Transaction> fyTransactions;
	public final LocalDate financialYear;
	public final boolean allTransactions;

	public List<String> breadcrumb() {
		return Arrays.stream(accountName.split(":")).toList();
	}

	public String description() {
		return account.name() + (account.isShares() ? " Worth " : " With Balance ");
	}

	public String financialPeriod() {
		return allTransactions ? fyTransactions.getFirst().asAt().getYear() + " - " + (financialYear.getYear() + 1) : financialYear.getYear() + " - " + (financialYear.getYear() + 1);
	}

	public boolean showRunningTotal() {
		return allTransactions || accountName.startsWith(INCOME_PREFIX) || accountName.startsWith(EXPENSES_PREFIX);
	}

	public boolean isShareAccount() {
		return account.isShares();
	}

	public boolean isAmountOnly() {
		return accountName.startsWith(INCOME_PREFIX) || accountName.startsWith(EXPENSES_PREFIX) || accountName.startsWith(EQUITY_PREFIX);
	}

	public Money balance() {
		if (accountName.startsWith(ASSETS_PREFIX) || accountName.startsWith(INCOME_PREFIX)) {
			return account.balance().abs();
		}
		return account.balance();
	}
}
