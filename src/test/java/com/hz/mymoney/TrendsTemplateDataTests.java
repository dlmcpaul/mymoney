package com.hz.mymoney;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.data.models.coa.Movement;
import com.hz.mymoney.ui.models.templates.TrendsTemplateData;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrendsTemplateDataTests {

	private static final String EXPENSE = "Expenses:Groceries";
	private static final String INCOME = "Income:Salary";
	private static final LocalDate TODAY = LocalDate.now();

	private static Movement movement(LocalDate date, String amount) {
		return new Movement(date, "Assets:Bank", "Movement", new Money(amount), Money.ONE, "", false, Money.ZERO, null);
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, new BigDecimal(expected).compareTo(actual.amount()),
				() -> "expected " + expected + " but was " + actual.amount());
	}

	private record Point(String name, BigDecimal value) {
	}

	private static List<Point> points(String json) {
		JsonNode root = JsonMapper.builder().build().readTree(json);
		assertTrue(root.isArray(), "dataset should be a JSON array");
		List<Point> result = new ArrayList<>();
		for (JsonNode node : root) {
			result.add(new Point(node.get("name").asString(), node.get("value").get("amount").decimalValue()));
		}
		return result;
	}

	private static void assertPoint(Point point, String name, String value) {
		assertEquals(name, point.name());
		assertEquals(0, new BigDecimal(value).compareTo(point.value()),
				() -> "expected " + value + " but was " + point.value());
	}

	@Test
	void getAccountReturnsConstructorValue() {
		assertEquals(EXPENSE, new TrendsTemplateData(EXPENSE, "30d", List.of()).getAccount());
	}

	@Nested
	class Total {

		@Test
		void emptyMovementsIsZero() {
			assertMoney("0", new TrendsTemplateData(EXPENSE, "30d", List.of()).total());
		}

		@Test
		void sumsMovementsInsidePeriod() {
			var data = new TrendsTemplateData(EXPENSE, "30d", List.of(
					movement(TODAY, "10.50"),
					movement(TODAY.minusDays(5), "20.25"),
					movement(TODAY.minusDays(29), "1")));

			assertMoney("31.75", data.total());
		}

		@Test
		void excludesMovementsBeforeStartAndAfterToday() {
			var data = new TrendsTemplateData(EXPENSE, "30d", List.of(
					movement(TODAY, "10"),
					movement(TODAY.minusDays(31), "1000"),
					movement(TODAY.plusDays(1), "2000")));

			assertMoney("10", data.total());
		}

		@Test
		void startDateIsInclusive() {
			var data = new TrendsTemplateData(EXPENSE, "30d", List.of(movement(TODAY.minusDays(30), "7")));

			assertMoney("7", data.total());
		}

		@Test
		void incomeAccountTotalIsAbsolute() {
			var data = new TrendsTemplateData(INCOME, "30d", List.of(
					movement(TODAY, "-100"),
					movement(TODAY.minusDays(1), "-50")));

			assertMoney("150", data.total());
		}

		@Test
		void nonIncomeAccountKeepsNegativeSign() {
			var data = new TrendsTemplateData(EXPENSE, "30d", List.of(movement(TODAY, "-40")));

			assertMoney("-40", data.total());
		}

		@ParameterizedTest
		@ValueSource(strings = {"30d", "6m", "1y", "2y", "5y", "10y"})
		void everySupportedPeriodIncludesToday(String period) {
			var data = new TrendsTemplateData(EXPENSE, period, List.of(movement(TODAY, "5")));

			assertMoney("5", data.total());
		}

		@Test
		void longerPeriodsIncludeOlderMovements() {
			List<Movement> movements = List.of(movement(TODAY, "1"), movement(TODAY.minusYears(3), "100"));

			assertMoney("1", new TrendsTemplateData(EXPENSE, "2y", movements).total());
			assertMoney("101", new TrendsTemplateData(EXPENSE, "5y", movements).total());
		}

		@Test
		void unsupportedPeriodThrows() {
			var data = new TrendsTemplateData(EXPENSE, "3w", List.of(movement(TODAY, "1")));

			var ex = assertThrows(IllegalStateException.class, data::total);
			assertTrue(ex.getMessage().contains("3w"));
		}
	}

	@Nested
	class DataSetAsJson {

		@Test
		void emptyMovementsProduceEmptyArray() {
			assertEquals("[]", new TrendsTemplateData(EXPENSE, "30d", List.of()).dataSetAsJson());
		}

		@Test
		void thirtyDaysGroupsByDaySortedAscending() {
			LocalDate earlier = TODAY.minusDays(3);
			var data = new TrendsTemplateData(EXPENSE, "30d", List.of(
					movement(TODAY, "5"),
					movement(earlier, "10"),
					movement(earlier, "2.50"),
					movement(TODAY.minusDays(40), "999")));

			List<Point> points = points(data.dataSetAsJson());

			assertEquals(2, points.size());
			assertPoint(points.get(0), earlier.format(DateTimeFormatter.ISO_LOCAL_DATE), "12.50");
			assertPoint(points.get(1), TODAY.format(DateTimeFormatter.ISO_LOCAL_DATE), "5");
		}

		@ParameterizedTest
		@ValueSource(strings = {"6m", "1y"})
		void monthPeriodsUseShortMonthName(String period) {
			LocalDate lastMonth = TODAY.minusMonths(1);
			var data = new TrendsTemplateData(EXPENSE, period, List.of(
					movement(TODAY, "3"),
					movement(lastMonth, "4"),
					movement(lastMonth, "6")));

			List<Point> points = points(data.dataSetAsJson());
			DateTimeFormatter month = DateTimeFormatter.ofPattern("MMM");

			assertEquals(2, points.size());
			assertPoint(points.get(0), lastMonth.format(month), "10");
			assertPoint(points.get(1), TODAY.format(month), "3");
		}

		@Test
		void twoYearsUsesMonthAndShortYear() {
			LocalDate lastYear = TODAY.minusYears(1);
			var data = new TrendsTemplateData(EXPENSE, "2y", List.of(
					movement(TODAY, "1"),
					movement(lastYear, "2")));

			List<Point> points = points(data.dataSetAsJson());
			DateTimeFormatter monthYear = DateTimeFormatter.ofPattern("MMM-yy");

			assertEquals(2, points.size());
			assertPoint(points.get(0), lastYear.format(monthYear), "2");
			assertPoint(points.get(1), TODAY.format(monthYear), "1");
		}

		@ParameterizedTest
		@ValueSource(strings = {"5y", "10y"})
		void yearPeriodsGroupByYear(String period) {
			LocalDate lastYear = TODAY.minusYears(1);
			var data = new TrendsTemplateData(EXPENSE, period, List.of(
					movement(TODAY, "1"),
					movement(lastYear.withDayOfYear(1), "2"),
					movement(lastYear.withDayOfYear(1).plusMonths(6), "3")));

			List<Point> points = points(data.dataSetAsJson());

			assertEquals(2, points.size());
			assertPoint(points.get(0), String.valueOf(lastYear.getYear()), "5");
			assertPoint(points.get(1), String.valueOf(TODAY.getYear()), "1");
		}

		@Test
		void incomeValuesAreAbsolute() {
			var data = new TrendsTemplateData(INCOME, "30d", List.of(
					movement(TODAY, "-80"),
					movement(TODAY, "-20")));

			List<Point> points = points(data.dataSetAsJson());

			assertEquals(1, points.size());
			assertPoint(points.getFirst(), TODAY.format(DateTimeFormatter.ISO_LOCAL_DATE), "100");
		}

		@Test
		void nonIncomeValuesKeepSign() {
			var data = new TrendsTemplateData(EXPENSE, "30d", List.of(movement(TODAY, "-15")));

			assertPoint(points(data.dataSetAsJson()).getFirst(), TODAY.format(DateTimeFormatter.ISO_LOCAL_DATE), "-15");
		}

		@Test
		void jsonListsNameBeforeValue() {
			var data = new TrendsTemplateData(EXPENSE, "30d", List.of(movement(TODAY, "1")));

			String json = data.dataSetAsJson();

			assertTrue(json.indexOf("\"name\"") < json.indexOf("\"value\""), json);
		}

		@Test
		void unsupportedPeriodThrows() {
			var data = new TrendsTemplateData(EXPENSE, "", List.of());

			assertThrows(IllegalStateException.class, data::dataSetAsJson);
		}
	}
}
