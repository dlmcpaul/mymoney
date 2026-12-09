package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.ui.models.RunningTotaler;
import java.time.LocalDate;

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

@WebMvcTest(controllers = AccountsController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class AccountsControllerTests extends ControllerTestSupport {

	@Test
	void accountsPage() throws Exception {
		mvc.perform(get("/accounts"))
				.andExpect(status().isOk())
				.andExpect(view().name("Accounts"))
				.andExpect(model().attribute("releaseVersion", VERSION))
				.andExpect(modelHasKeys("accounts", "incomeExpenseHistory"));
		verify(modelBuilderService).createAccountsTemplateData();
		verify(modelBuilderService).createIncomeExpenseHistory();
	}

	@Test
	void singleAccountWithoutFinancialYear() throws Exception {
		mvc.perform(get("/accounts/{name}", "Assets:Bank"))
				.andExpect(status().isOk())
				.andExpect(view().name("SingleAccount"))
				.andExpect(model().attribute("accountName", "Assets:Bank"))
				.andExpect(model().attribute("totaler", instanceOf(RunningTotaler.class)));
		verify(modelBuilderService).createSingleAccountData("Assets:Bank", null);
	}

	@Test
	void singleAccountWithFinancialYear() throws Exception {
		mvc.perform(get("/accounts/{name}", "Assets:Bank").param("fy", "2025-07-01"))
				.andExpect(status().isOk());
		verify(modelBuilderService).createSingleAccountData("Assets:Bank", LocalDate.of(2025, 7, 1));
	}

	@Test
	void previousFinancialYear() throws Exception {
		MvcResult result = mvc.perform(htmxGet("/accounts/financial-year")
						.param("currentFY", "2025-07-01").param("direction", "prev"))
				.andExpect(status().isOk())
				.andReturn();

		verify(modelBuilderService).createAccountsTemplateData(LocalDate.of(2024, 7, 1), LocalDate.of(2025, 6, 30));
		verify(modelBuilderService).createIncomeExpenseHistory(LocalDate.of(2024, 7, 1));
		assertThat(fragments(result)).containsExactly(
				"fragments/Common :: AccountsHeader", "fragments/Account :: AccountsBody");
	}

	@Test
	void nextFinancialYear() throws Exception {
		mvc.perform(htmxGet("/accounts/financial-year")
						.param("currentFY", "2025-07-01").param("direction", "next"))
				.andExpect(status().isOk());

		verify(modelBuilderService).createAccountsTemplateData(LocalDate.of(2026, 7, 1), LocalDate.of(2027, 6, 30));
		verify(modelBuilderService).createIncomeExpenseHistory(LocalDate.of(2026, 7, 1));
	}

	@Test
	void invalidDirectionStillReturnsFragmentsWithoutData() throws Exception {
		MvcResult result = mvc.perform(htmxGet("/accounts/financial-year")
						.param("currentFY", "2025-07-01").param("direction", "sideways"))
				.andExpect(status().isOk())
				.andExpect(modelLacksKeys("accounts", "incomeExpenseHistory"))
				.andReturn();

		verify(modelBuilderService, never()).createAccountsTemplateData(any(), any());
		assertThat(fragments(result)).hasSize(2);
	}

}
