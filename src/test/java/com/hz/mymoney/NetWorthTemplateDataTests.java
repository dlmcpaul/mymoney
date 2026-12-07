package com.hz.mymoney;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.Account;
import com.hz.mymoney.ui.models.NetAssetLiabilityPosition;
import com.hz.mymoney.ui.models.templates.NetWorthTemplateData;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NetWorthTemplateDataTests {

	private static final LocalDate CURRENT = LocalDate.of(2026, 6, 1);
	private static final LocalDate MID = LocalDate.of(2025, 12, 1);
	private static final LocalDate LAST_YEAR = LocalDate.of(2025, 6, 1);
	private static final LocalDate EARLIEST = LocalDate.of(2024, 6, 1);

	private static Account account(String fullName, String balance) {
		String name = fullName.substring(fullName.lastIndexOf(':') + 1);
		return new Account(name, fullName, "Cash", new Money(balance), false, null);
	}

	private static NetAssetLiabilityPosition position(LocalDate asAt, String assets, String liabilities) {
		NetAssetLiabilityPosition position = new NetAssetLiabilityPosition(asAt);
		position.addAssetAccount(account("Assets:Cash:Bank", assets));
		position.addLiabilityAccount(account("Liabilities:Credit:Card", liabilities));
		return position;
	}

	private static NetWorthTemplateData standardData() {
		return new NetWorthTemplateData(List.of(
				position(CURRENT, "1500.00", "-300.00"),
				position(MID, "1200.00", "-400.00"),
				position(LAST_YEAR, "1000.00", "-500.00"),
				position(EARLIEST, "800.00", "-600.00")));
	}

	private static void assertAmounts(List<String> expected, List<BigDecimal> actual) {
		assertEquals(expected.size(), actual.size(), "list size");
		for (int i = 0; i < expected.size(); i++) {
			assertEquals(0, new BigDecimal(expected.get(i)).compareTo(actual.get(i)),
					"index " + i + ": expected " + expected.get(i) + " but was " + actual.get(i));
		}
	}

	@Nested
	class Construction {

		@Test
		void emptyListThrows() {
			List<NetAssetLiabilityPosition> empty = List.of();
			assertThrows(NoSuchElementException.class, () -> new NetWorthTemplateData(empty));
		}

		@Test
		void copiesInputList() {
			List<NetAssetLiabilityPosition> positions = new ArrayList<>();
			positions.add(position(CURRENT, "1500.00", "-300.00"));
			NetWorthTemplateData data = new NetWorthTemplateData(positions);

			positions.add(position(EARLIEST, "1.00", "-1.00"));

			assertEquals(CURRENT, data.earliestDate());
			assertEquals(List.of("2026-06"), data.xAxisLabels());
		}
	}

	@Nested
	class CurrentPosition {

		@Test
		void usesFirstPositionAsCurrent() {
			NetWorthTemplateData data = standardData();
			assertEquals(new Money("1500.00"), data.getCurrentAssetBalance());
			assertEquals(new Money("-300.00"), data.getCurrentLiabilityBalance());
			assertEquals(new Money("1200.00"), data.getCurrentNetPosition());
		}

		@Test
		void sumsMultipleAccounts() {
			NetAssetLiabilityPosition current = new NetAssetLiabilityPosition(CURRENT);
			current.addAssetAccount(account("Assets:Cash:Bank", "100.00"));
			current.addAssetAccount(account("Assets:Investment:Shares", "250.50"));
			current.addLiabilityAccount(account("Liabilities:Credit:Card", "-40.25"));
			current.addLiabilityAccount(account("Liabilities:Mortgage:Home", "-200.00"));

			NetWorthTemplateData data = new NetWorthTemplateData(List.of(current));

			assertEquals(new Money("350.50"), data.getCurrentAssetBalance());
			assertEquals(new Money("-240.25"), data.getCurrentLiabilityBalance());
			assertEquals(new Money("110.25"), data.getCurrentNetPosition());
		}

		@Test
		void positionWithNoAccountsIsZero() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(new NetAssetLiabilityPosition(CURRENT)));
			assertEquals(Money.ZERO, data.getCurrentAssetBalance());
			assertEquals(Money.ZERO, data.getCurrentLiabilityBalance());
			assertEquals(Money.ZERO, data.getCurrentNetPosition());
		}
	}

	@Nested
	class LastYearPosition {

		@Test
		void findsPositionOneYearBeforeCurrent() {
			NetWorthTemplateData data = standardData();
			assertEquals(new Money("1000.00"), data.getLastYearAssetBalance());
			assertEquals(new Money("-500.00"), data.getLastYearLiabilityBalance());
			assertEquals(new Money("500.00"), data.getLastYearNetPosition());
		}

		@Test
		void matchesFirstOfMonthWhenCurrentIsMidMonth() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(
					position(LocalDate.of(2026, 6, 15), "1500.00", "-300.00"),
					position(LAST_YEAR, "1000.00", "-500.00")));

			assertEquals(new Money("1000.00"), data.getLastYearAssetBalance());
		}

		@Test
		void doesNotMatchSameMonthOnDifferentDay() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(
					position(CURRENT, "1500.00", "-300.00"),
					position(LocalDate.of(2025, 6, 30), "1000.00", "-500.00")));

			assertEquals(Money.ZERO, data.getLastYearAssetBalance());
			assertEquals(Money.ZERO, data.getLastYearLiabilityBalance());
			assertEquals(Money.ZERO, data.getLastYearNetPosition());
		}

		@Test
		void missingLastYearIsZero() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(
					position(CURRENT, "1500.00", "-300.00"),
					position(MID, "1200.00", "-400.00")));

			assertEquals(Money.ZERO, data.getLastYearAssetBalance());
			assertEquals(Money.ZERO, data.getLastYearLiabilityBalance());
			assertEquals(Money.ZERO, data.getLastYearNetPosition());
		}

		@Test
		void usesFirstMatchWhenDuplicated() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(
					position(CURRENT, "1500.00", "-300.00"),
					position(LAST_YEAR, "1000.00", "-500.00"),
					position(LAST_YEAR, "9999.00", "-9999.00")));

			assertEquals(new Money("1000.00"), data.getLastYearAssetBalance());
		}
	}

	@Nested
	class Differences {

		@Test
		void assetDifference() {
			assertEquals(new Money("500.00"), standardData().assetDifference());
		}

		@Test
		void liabilityDifferenceComparesAbsoluteValues() {
			// |-300| - |-500|: owing less than last year gives a negative difference
			assertEquals(new Money("-200.00"), standardData().liabilityDifference());
		}

		@Test
		void liabilityDifferenceIsPositiveWhenDebtGrows() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(
					position(CURRENT, "1000.00", "-800.00"),
					position(LAST_YEAR, "1000.00", "-500.00")));

			assertEquals(new Money("300.00"), data.liabilityDifference());
		}

		@Test
		void netWorthDifference() {
			assertEquals(new Money("700.00"), standardData().netWorthDifference());
		}

		@Test
		void differencesAgainstMissingLastYearEqualCurrentValues() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(position(CURRENT, "1500.00", "-300.00")));

			assertEquals(new Money("1500.00"), data.assetDifference());
			assertEquals(new Money("300.00"), data.liabilityDifference());
			assertEquals(new Money("1200.00"), data.netWorthDifference());
		}
	}

	@Nested
	class Dates {

		@Test
		void earliestAndLatestDates() {
			NetWorthTemplateData data = standardData();
			assertEquals(EARLIEST, data.earliestDate());
			assertEquals(CURRENT, data.latestDate());
		}

		@Test
		void singlePositionIsBothEarliestAndLatest() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(position(CURRENT, "1.00", "-1.00")));
			assertEquals(CURRENT, data.earliestDate());
			assertEquals(CURRENT, data.latestDate());
		}
	}

	@Nested
	class ChartSeries {

		@Test
		void xAxisLabelsAreOldestFirstAsYearMonth() {
			assertEquals(List.of("2024-06", "2025-06", "2025-12", "2026-06"), standardData().xAxisLabels());
		}

		@Test
		void yAxisNetValuesAreOldestFirst() {
			assertAmounts(List.of("200", "500", "800", "1200"), standardData().yAxisNetValues());
		}

		@Test
		void yAxisAssetValuesAreOldestFirst() {
			assertAmounts(List.of("800", "1000", "1200", "1500"), standardData().yAxisAssetValues());
		}

		@Test
		void yAxisLiabValuesAreOldestFirst() {
			assertAmounts(List.of("-600", "-500", "-400", "-300"), standardData().yAxisLiabValues());
		}

		@Test
		void seriesHaveSameLengthAsLabels() {
			NetWorthTemplateData data = standardData();
			int size = data.xAxisLabels().size();
			assertEquals(size, data.yAxisNetValues().size());
			assertEquals(size, data.yAxisAssetValues().size());
			assertEquals(size, data.yAxisLiabValues().size());
		}

		@Test
		void repeatedCallsReturnSameOrder() {
			NetWorthTemplateData data = standardData();
			assertEquals(data.xAxisLabels(), data.xAxisLabels());
			assertAmounts(List.of("200", "500", "800", "1200"), data.yAxisNetValues());
			assertAmounts(List.of("200", "500", "800", "1200"), data.yAxisNetValues());
			assertEquals(CURRENT, data.latestDate());
		}

		@Test
		void emptyPositionsContributeZero() {
			NetWorthTemplateData data = new NetWorthTemplateData(List.of(
					new NetAssetLiabilityPosition(CURRENT),
					position(LAST_YEAR, "1000.00", "-500.00")));

			assertAmounts(List.of("500", "0"), data.yAxisNetValues());
			assertAmounts(List.of("1000", "0"), data.yAxisAssetValues());
			assertAmounts(List.of("-500", "0"), data.yAxisLiabValues());
		}
	}
}
