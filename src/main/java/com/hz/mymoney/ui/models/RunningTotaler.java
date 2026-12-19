package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.AccountName;

import java.util.List;

import static com.hz.mymoney.configuration.AccountConstants.INCOME_PREFIX;

public class RunningTotaler {
	Money runningTotal;
	AccountName accountName;

	public RunningTotaler() {
		this.accountName = new AccountName("");
	}

	public RunningTotaler(String accountName) {
		this.accountName = new AccountName(accountName);
	}

	public Money calculateTotal(int index, List<Transaction> transactions) {
		if (index == 1) {
			runningTotal = transactions.getFirst().amount();
		} else {
			runningTotal = runningTotal.add(transactions.get(index-1).amount());
		}

		if (accountName.startsWith(INCOME_PREFIX)) {
			return runningTotal.abs();
		}

		return runningTotal;
	}

}
