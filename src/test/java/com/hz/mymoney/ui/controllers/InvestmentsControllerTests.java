package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.ui.models.templates.InvestmentsTemplateData;
import java.util.List;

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

@WebMvcTest(controllers = InvestmentsController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class InvestmentsControllerTests extends ControllerTestSupport {

	private InvestmentsTemplateData data(String marketValue) {
		InvestmentsTemplateData data = mock(InvestmentsTemplateData.class);
		when(data.getMarketValue()).thenReturn(marketValue);
		return data;
	}

	@Test
	void defaultsToCurrentInvestments() throws Exception {
		InvestmentsTemplateData current = data("$1,000.00");
		when(modelBuilderService.createCurrentInvestmentsTemplateData()).thenReturn(current);

		mvc.perform(get("/investments"))
				.andExpect(status().isOk())
				.andExpect(view().name("Investments"))
				.andExpect(model().attribute("titleText", "Current Investments"))
				.andExpect(model().attribute("nextDisplayMode", "historical"))
				.andExpect(model().attribute("investmentsData", current))
				.andExpect(model().attribute("totalValue", "$1,000.00"));
		verify(fileUpdateService).reloadCommodities();
		verify(modelBuilderService, never()).createPriorInvestmentsTemplateData();
	}

	@Test
	void historicalInvestments() throws Exception {
		InvestmentsTemplateData prior = data("$500.00");
		when(modelBuilderService.createPriorInvestmentsTemplateData()).thenReturn(prior);

		mvc.perform(get("/investments").param("nextDisplayMode", "historical"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("titleText", "Historical Investments"))
				.andExpect(model().attribute("nextDisplayMode", "current"))
				.andExpect(model().attribute("totalValue", "$500.00"));
		verify(modelBuilderService, never()).createCurrentInvestmentsTemplateData();
	}

	@Test
	void missingDataStillRendersPage() throws Exception {
		mvc.perform(get("/investments"))
				.andExpect(status().isOk())
				.andExpect(view().name("Investments"))
				.andExpect(modelLacksKeys("totalValue"));
	}

	@Test
	void investmentListForCode() throws Exception {
		when(modelBuilderService.getInvestmentTransactionsFor("VAS")).thenReturn(List.of());

		MvcResult result = mvc.perform(htmxGet("/investments/list").param("code", "VAS"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("code", "VAS"))
				.andExpect(model().attribute("investments", List.of()))
				.andReturn();

		assertThat(fragments(result)).containsExactly("fragments/Investment :: InvestmentList");
	}
}
