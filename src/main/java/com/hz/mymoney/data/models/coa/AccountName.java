package com.hz.mymoney.data.models.coa;

import com.hz.mymoney.configuration.AccountConstants;

import java.util.Arrays;

public record AccountName(String value) {

	public boolean isOneOf(String accounts) {
		return Arrays.stream(accounts.toLowerCase()
						.split(","))
				.anyMatch(acc -> value.toLowerCase().startsWith(acc));
	}

	public boolean startsWith(String prefix) {
		return value.toLowerCase().startsWith(prefix.toLowerCase());
	}

	public boolean equalsIgnoreCase(String account) {
		return value.equalsIgnoreCase(account);
	}

	public boolean isManagedFund() {
		return this.startsWith(AccountConstants.FUND_ACCOUNTS);
	}

	public String getSimpleName() {
		int lastColon = value.lastIndexOf(":");
		return ("" + value.charAt(lastColon + 1)).toUpperCase() + value.substring(value.lastIndexOf(":") + 2);     // Uppercase first letter
	}

	public String getCategory() {
		if (value.contains(":")) {
			if (value.indexOf(":") == value.lastIndexOf(":")) {
				return value.substring(value.lastIndexOf(":") + 1);
			}
			return value.split(":")[1];
		}
		return "";
	}

	public int compareTo(AccountName accountName) {
		return this.value.compareTo(accountName.value);
	}
}
