package com.hz.mymoney.ui.controllers;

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

@WebMvcTest(controllers = TrendsController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class TrendsControllerTests extends ControllerTestSupport {

	private static final List<String> FRAGMENTS = List.of(
			"Trends :: #trendPeriodButtons", "Trends :: #TrendsGraph", "Trends :: #trendsTotal");

	@Test
	void trendsPageDefaultsToThirtyDays() throws Exception {
		mvc.perform(get("/trends"))
				.andExpect(status().isOk())
				.andExpect(view().name("Trends"))
				.andExpect(model().attribute("activeButton", "30d"))
				.andExpect(modelHasKeys("trendsData"));
		verify(modelBuilderService).createTrendsTemplateData("", "30d");
	}

	@Test
	void periodButtonClick() throws Exception {
		MvcResult result = mvc.perform(htmxGet("/click/trend-period")
						.param("button", "1y").param("accounts", "Expenses:Food"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("activeButton", "1y"))
				.andReturn();

		verify(modelBuilderService).createTrendsTemplateData("Expenses:Food", "1y");
		assertThat(fragments(result)).isEqualTo(FRAGMENTS);
	}

	@Test
	void accountChange() throws Exception {
		MvcResult result = mvc.perform(htmxGet("/trends/account")
						.param("accounts", "Income:Salary").param("trendPeriod", "90d"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("activeButton", "90d"))
				.andReturn();

		verify(modelBuilderService).createTrendsTemplateData("Income:Salary", "90d");
		assertThat(fragments(result)).isEqualTo(FRAGMENTS);
	}

	@Test
	void serviceFailureStillReturnsFragments() throws Exception {
		when(modelBuilderService.createTrendsTemplateData(anyString(), anyString())).thenThrow(new IllegalArgumentException("bad period"));

		MvcResult result = mvc.perform(htmxGet("/trends/account")
						.param("accounts", "x").param("trendPeriod", "zz"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("activeButton", "zz"))
				.andExpect(modelLacksKeys("trendsData"))
				.andReturn();

		assertThat(fragments(result)).isEqualTo(FRAGMENTS);
	}
}
