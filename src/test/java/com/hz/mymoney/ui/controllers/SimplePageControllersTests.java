package com.hz.mymoney.ui.controllers;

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

/** Equity, Net Worth, Scheduled and Super are read-only pages with a single GET each. */
@WebMvcTest(controllers = {EquityController.class, NetWorthController.class, ScheduledController.class, SuperController.class}, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class SimplePageControllersTests extends ControllerTestSupport {

	@Test
	void equityPage() throws Exception {
		mvc.perform(get("/equity"))
				.andExpect(status().isOk())
				.andExpect(view().name("Equity"))
				.andExpect(model().attribute("releaseVersion", VERSION))
				.andExpect(modelHasKeys("accounts", "menuList", "today"));
		verify(modelBuilderService).createEquityTemplateData();
	}

	@Test
	void netWorthPage() throws Exception {
		mvc.perform(get("/net-worth"))
				.andExpect(status().isOk())
				.andExpect(view().name("NetWorth"))
				.andExpect(modelHasKeys("netWorth", "assetMixData", "liabilityMixData"));
		verify(modelBuilderService).createNetWorthTemplateData();
		verify(modelBuilderService).createAssetMixData();
		verify(modelBuilderService).createLiabilityMixData();
	}

	@Test
	void scheduledPage() throws Exception {
		mvc.perform(get("/scheduled"))
				.andExpect(status().isOk())
				.andExpect(view().name("Scheduled"))
				.andExpect(modelHasKeys("schedules", "incomeExpense"));
		verify(modelBuilderService).getScheduledTransactions();
		verify(modelBuilderService).createIncomeExpense();
	}

	@Test
	void superPage() throws Exception {
		mvc.perform(get("/super"))
				.andExpect(status().isOk())
				.andExpect(view().name("Superannuation"))
				.andExpect(modelHasKeys("accounts"));
		verify(modelBuilderService).createSuperTemplateData();
	}

	@Test
	void pageStillRendersWhenServiceFails() throws Exception {
		when(modelBuilderService.createEquityTemplateData()).thenThrow(new IllegalStateException("boom"));

		mvc.perform(get("/equity"))
				.andExpect(status().isOk())
				.andExpect(view().name("Equity"))
				.andExpect(model().attribute("releaseVersion", VERSION))
				.andExpect(modelLacksKeys("accounts"));
	}
}
