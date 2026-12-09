package com.hz.mymoney.ui.models.templates;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.InvestmentSummary;
import com.hz.mymoney.ui.models.charts.InvestmentTotal;
import com.hz.mymoney.ui.models.charts.MarketValue;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InvestmentsTemplateDataTests {

	private static Money money(String amount) {
		return new Money(new BigDecimal(amount), Money.AUSTRALIAN, Money.DOLLAR_SYMBOL);
	}

	private static InvestmentSummary summary(String code, String count, String balance, String costBase, String netProfitLoss) {
		return new InvestmentSummary(code, new BigDecimal(count), money("1"), money("1"), money(balance),
				money(costBase), Money.ZERO, Money.ZERO, money(netProfitLoss),
				LocalDate.of(2020, 1, 1), LocalDate.of(2025, 1, 1), null);
	}

	private static InvestmentsTemplateData data(String mode, InvestmentSummary... summaries) {
		InvestmentsTemplateData data = new InvestmentsTemplateData(mode);
		data.getInvestmentSummaries().addAll(List.of(summaries));
		return data;
	}

	private static void assertMoney(String expected, Money actual) {
		assertEquals(0, money(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual.amount());
	}

	private static List<String> names(List<MarketValue> values) {
		return values.stream().map(MarketValue::getName).toList();
	}

	@Test
	void startsEmptyWithGivenMode() {
		InvestmentsTemplateData data = new InvestmentsTemplateData("Current");

		assertEquals("Current", data.getMode());
		assertTrue(data.getInvestmentSummaries().isEmpty());
		assertTrue(data.getInvestmentTotals().isEmpty());
		assertTrue(data.getMarketValues().isEmpty());
		assertTrue(data.getTop20Profits().isEmpty());
		assertMoney("0", data.getTotalProfitOrLoss());
		assertMoney("0", data.getTotalOutlay());
	}

	@Test
	void filtersSummariesByCode() {
		InvestmentSummary bhp = summary("BHP", "10", "100", "80", "20");
		InvestmentSummary cba = summary("CBA", "5", "500", "450", "50");
		InvestmentSummary bhpAgain = summary("BHP", "2", "20", "25", "-5");
		InvestmentsTemplateData data = data("Current", bhp, cba, bhpAgain);

		assertEquals(List.of(bhp, bhpAgain), data.getInvestmentSummaries("BHP"));
		assertEquals(List.of(cba), data.getInvestmentSummaries("CBA"));
		assertTrue(data.getInvestmentSummaries("XYZ").isEmpty());
	}

	@Test
	void investmentTotalsUseCodeAndTruncatedCount() {
		InvestmentsTemplateData data = data("Current",
				summary("BHP", "10.75", "100", "80", "20"),
				summary("CBA", "5", "500", "450", "50"));

		List<InvestmentTotal> totals = data.getInvestmentTotals();

		assertEquals(List.of(new InvestmentTotal("BHP", 10), new InvestmentTotal("CBA", 5)), totals);
	}

	@Test
	void marketValuesUseBalanceInOriginalOrder() {
		InvestmentsTemplateData data = data("Current",
				summary("BHP", "10", "100", "80", "20"),
				summary("CBA", "5", "500", "450", "50"));

		List<MarketValue> values = data.getMarketValues();

		assertEquals(List.of("BHP", "CBA"), names(values));
		assertMoney("100", values.get(0).getValue());
		assertMoney("500", values.get(1).getValue());
	}

	@Test
	void top20ProfitsExcludesLossesAndZeroAndSortsDescending() {
		InvestmentsTemplateData data = data("Prior",
				summary("LOW", "1", "10", "5", "5"),
				summary("LOSS", "1", "10", "20", "-10"),
				summary("FLAT", "1", "10", "10", "0"),
				summary("HIGH", "1", "100", "10", "90"),
				summary("MID", "1", "50", "10", "40"));

		List<MarketValue> profits = data.getTop20Profits();

		assertEquals(List.of("HIGH", "MID", "LOW"), names(profits));
		assertMoney("90", profits.get(0).getValue());
		assertMoney("40", profits.get(1).getValue());
		assertMoney("5", profits.get(2).getValue());
	}

	@Test
	void top20ProfitsKeepsOnlyTheTwentyLargest() {
		InvestmentsTemplateData data = new InvestmentsTemplateData("Prior");
		IntStream.rangeClosed(1, 25).forEach(i ->
				data.getInvestmentSummaries().add(summary("C" + i, "1", "1", "1", String.valueOf(i))));

		List<MarketValue> profits = data.getTop20Profits();

		assertEquals(20, profits.size());
		assertEquals("C25", profits.getFirst().getName());
		assertEquals("C6", profits.getLast().getName());
	}

	@Test
	void totalsSumProfitOrLossAndCostBase() {
		InvestmentsTemplateData data = data("Prior",
				summary("BHP", "10", "100", "80.50", "20"),
				summary("CBA", "5", "500", "450.25", "50"),
				summary("XYZ", "0", "0", "100", "-30.10"));

		assertMoney("39.90", data.getTotalProfitOrLoss());
		assertMoney("630.75", data.getTotalOutlay());
	}

	@Test
	void currentModeMarketValueIsSumOfBalances() {
		InvestmentsTemplateData data = data("Current",
				summary("BHP", "10", "100.10", "80", "20"),
				summary("CBA", "5", "500.20", "450", "-50"));

		assertEquals(money("600.30").formatCurrency(), data.getMarketValue());
	}

	@Test
	void modeIsCaseInsensitive() {
		InvestmentsTemplateData data = data("cUrReNt",
				summary("BHP", "10", "100", "80", "20"));

		assertEquals(money("100").formatCurrency(), data.getMarketValue());
		assertEquals(List.of("BHP"), jsonNames(data.getMarketValuesJson()));
	}

	@Test
	void otherModesMarketValueIsTotalProfitOrLoss() {
		InvestmentsTemplateData data = data("Prior",
				summary("BHP", "10", "100", "80", "20"),
				summary("CBA", "5", "500", "450", "-50"));

		assertEquals(money("-30").formatCurrency(), data.getMarketValue());
	}

	@Test
	void currentModeJsonContainsAllMarketValues() {
		InvestmentsTemplateData data = data("Current",
				summary("BHP", "10", "100", "80", "20"),
				summary("LOSS", "5", "500", "550", "-50"));

		String json = data.getMarketValuesJson();

		assertEquals(List.of("BHP", "LOSS"), jsonNames(json));
		assertTrue(json.indexOf("\"name\"") < json.indexOf("\"value\""), "name is written before value");
	}

	@Test
	void otherModesJsonContainsOnlyProfits() {
		InvestmentsTemplateData data = data("Prior",
				summary("SMALL", "10", "100", "80", "20"),
				summary("LOSS", "5", "500", "550", "-50"),
				summary("BIG", "5", "500", "100", "400"));

		assertEquals(List.of("BIG", "SMALL"), jsonNames(data.getMarketValuesJson()));
	}

	@Test
	void emptyDataProducesEmptyJsonArray() {
		assertEquals("[]", new InvestmentsTemplateData("Current").getMarketValuesJson());
		assertEquals("[]", new InvestmentsTemplateData("Prior").getMarketValuesJson());
	}

	private static List<String> jsonNames(String json) {
		JsonNode root = JsonMapper.builder().build().readTree(json);
		assertTrue(root.isArray());
		List<String> names = new ArrayList<>();
		root.forEach(node -> names.add(node.get("name").asString()));
		return names;
	}
}
