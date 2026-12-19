package com.hz.mymoney.data.models.coa;

import java.util.Arrays;

public record AccountName(String value) {

	public boolean isAccountOneOf(String accounts) {
		return Arrays.stream(accounts.toLowerCase()
						.split(","))
				.anyMatch(acc -> value.toLowerCase().startsWith(acc));
	}

	public boolean startsWith(String prefix) {
		return value.toLowerCase().startsWith(prefix.toLowerCase());
	}

	public boolean isExact(String account) {
		return value.equalsIgnoreCase(account);
	}
}
