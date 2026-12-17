package com.hz.mymoney.ui.models.support;

import java.util.List;

public final class Recurrence {
	private Recurrence() {}

	private static final List<Alias> plural = List.of(
			new Alias("d", "Days"),
			new Alias("w", "Weeks"),
			new Alias("m", "Months"),
			new Alias("y", "Years"),
			new Alias("D", "Days"),
			new Alias("W", "Weeks"),
			new Alias("M", "Months"),
			new Alias("Y", "Years")
	);

	private static final List<Alias> singular = List.of(
			new Alias("d", "Day"),
			new Alias("w", "Week"),
			new Alias("m", "Month"),
			new Alias("y", "Year"),
			new Alias("D", "Day"),
			new Alias("W", "Week"),
			new Alias("M", "Month"),
			new Alias("Y", "Year")
	);

	public static String makeRecurrence(int count, String code) {
		if (count == 1) {
			return singular.stream().filter(alias -> alias.code().equals(code)).findFirst().orElseThrow().value();
		} else if (count > 1) {
			return count + " " + plural.stream().filter(alias -> alias.code().equals(code)).findFirst().orElseThrow().value();
		}
		return "Unknown";
	}

}
