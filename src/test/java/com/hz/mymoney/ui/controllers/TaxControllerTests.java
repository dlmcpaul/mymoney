package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.Transaction;
import com.hz.mymoney.ui.models.templates.TaxTemplateData;
import com.hz.mymoney.ui.models.templates.TaxYear;
import com.hz.mymoney.ui.models.RunningTotaler;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import static com.hz.mymoney.configuration.AccountConstants.SALARY_INCOME;

import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = TaxController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class TaxControllerTests extends ControllerTestSupport {

	@Autowired
	private TaxController controller;

	private final Transaction currentSalary = salary(LocalDate.of(2026, 1, 15), "5000");
	private final Transaction lastSalary = salary(LocalDate.of(2025, 1, 15), "4000");

	private static Transaction salary(LocalDate date, String amount) {
		return new Transaction(date, "Pay", new Money(amount), SALARY_INCOME, "Assets:Bank", false, Money.ZERO);
	}

	private static TaxYear year(Transaction income) {
		return new TaxYear(List.of(income), List.of(), List.of(), List.of(), List.of());
	}

	@BeforeEach
	void resetCachedTaxData() {
		// The controller caches tax data between requests, so clear it to keep tests independent.
		ReflectionTestUtils.setField(controller, "taxTemplateData", null);
		when(modelBuilderService.createTaxTemplateData())
				.thenReturn(new TaxTemplateData(year(currentSalary), year(lastSalary)));
	}

	@Test
	void taxPage() throws Exception {
		mvc.perform(get("/tax"))
				.andExpect(status().isOk())
				.andExpect(view().name("TaxEstimate"))
				.andExpect(model().attribute("taxData", instanceOf(TaxTemplateData.class)))
				.andExpect(model().attribute("transactions", List.of()))
				.andExpect(model().attribute("totaler", instanceOf(RunningTotaler.class)));
	}

	@Test
	void currentYearIncomeBreakdown() throws Exception {
		MvcResult result = mvc.perform(htmxGet("/tax/breakdown")
						.param("tax_year_code", "current").param("breakdown_code", "income"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("transactions", List.of(currentSalary)))
				.andExpect(model().attribute("releaseVersion", VERSION))
				.andReturn();

		assertThat(fragments(result)).containsExactly("fragments/Tax :: Breakdown");
	}

	@Test
	void lastYearCodeIsCaseInsensitive() throws Exception {
		mvc.perform(htmxGet("/tax/breakdown")
						.param("tax_year_code", "LAST").param("breakdown_code", "income"))
				.andExpect(model().attribute("transactions", List.of(lastSalary)));
	}

	@Test
	void everyBreakdownCodeIsAccepted() throws Exception {
		for (String code : List.of("investment", "tax_expenses", "donations", "tax_salary", "tax_payg", "franking_credits")) {
			mvc.perform(htmxGet("/tax/breakdown")
							.param("tax_year_code", "current").param("breakdown_code", code))
					.andExpect(status().isOk())
					.andExpect(model().attribute("transactions", List.of()));
		}
	}

	@Test
	void unknownBreakdownCodeLeavesTransactionsOut() throws Exception {
		mvc.perform(htmxGet("/tax/breakdown")
						.param("tax_year_code", "current").param("breakdown_code", "bogus"))
				.andExpect(status().isOk())
				.andExpect(modelLacksKeys("transactions"));
	}

	@Test
	void unknownTaxYearLeavesTransactionsOut() throws Exception {
		mvc.perform(htmxGet("/tax/breakdown")
						.param("tax_year_code", "next").param("breakdown_code", "income"))
				.andExpect(status().isOk())
				.andExpect(modelLacksKeys("transactions"));
	}

	@Test
	void breakdownReusesDataLoadedByTaxPage() throws Exception {
		mvc.perform(get("/tax"));
		mvc.perform(htmxGet("/tax/breakdown").param("tax_year_code", "current").param("breakdown_code", "income"));
		mvc.perform(htmxGet("/tax/breakdown").param("tax_year_code", "last").param("breakdown_code", "income"));

		verify(modelBuilderService, times(1)).createTaxTemplateData();
	}
}
