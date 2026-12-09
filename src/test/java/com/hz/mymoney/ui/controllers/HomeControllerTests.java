package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.data.models.coa.Schedule;
import com.hz.mymoney.ui.models.Toast;
import java.time.LocalDate;
import java.util.Optional;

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

@WebMvcTest(controllers = HomeController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class HomeControllerTests extends ControllerTestSupport {

	@Test
	void homePage() throws Exception {
		mvc.perform(get("/"))
				.andExpect(status().isOk())
				.andExpect(view().name("index"))
				.andExpect(model().attribute("releaseVersion", VERSION))
				.andExpect(modelHasKeys("healthIndicators"));
		verify(modelBuilderService).createHealthIndicators();
		verify(modelBuilderService).createCurrentPosition();
	}

	@Test
	void homePageShowsFlashMessage() throws Exception {
		MvcResult result = mvc.perform(get("/").flashAttr("message", new Toast("success", "Done", "Hello there")))
				.andExpect(status().isOk())
				.andReturn();

		assertThat(trigger(result)).contains("showMessage").contains("Hello there");
	}

	@Test
	void scheduleModalShowsSchedule() throws Exception {
		Schedule schedule = mock(Schedule.class);
		when(modelBuilderService.getSchedule("Rent")).thenReturn(Optional.of(schedule));

		MvcResult result = mvc.perform(htmxGet("/schedule-modal").param("scheduleDescription", "Rent"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("schedule", schedule))
				.andReturn();

		assertThat(fragments(result)).containsExactly("fragments/Modals :: ScheduleModal");
		assertThat(trigger(result)).contains("showScheduleModal");
	}

	@Test
	void scheduleModalWithUnknownScheduleHasNoModelEntry() throws Exception {
		when(modelBuilderService.getSchedule("Nope")).thenReturn(Optional.empty());

		mvc.perform(htmxGet("/schedule-modal").param("scheduleDescription", "Nope"))
				.andExpect(status().isOk())
				.andExpect(modelLacksKeys("schedule"));
	}

	@Test
	void scheduleModalFailureFallsBackToScheduleList() throws Exception {
		when(modelBuilderService.getSchedule("Rent")).thenThrow(new IllegalStateException("broken"));

		MvcResult result = mvc.perform(htmxGet("/schedule-modal").param("scheduleDescription", "Rent"))
				.andExpect(status().isOk())
				.andReturn();

		assertThat(fragments(result)).containsExactly(
				"fragments/Schedules :: ScheduleList (schedules=${scheduledTransactions})");
		assertThat(trigger(result)).contains("error").contains("broken");
	}

	@Test
	void incomeExpensesForDate() throws Exception {
		MvcResult result = mvc.perform(htmxGet("/income-expenses").param("pnlDate", "2026-03-01"))
				.andExpect(status().isOk())
				.andReturn();

		verify(modelBuilderService).createMonthlyIncomeExpense(LocalDate.of(2026, 3, 1));
		assertThat(fragments(result)).containsExactly(
				"fragments/IncomeExpense :: IncomeExpenseHeader", "fragments/IncomeExpense :: IncomeExpenseBody");
	}

	@Test
	void saveLedgerSuccess() throws Exception {
		MvcResult result = mvc.perform(htmxPost("/ledger"))
				.andExpect(status().isOk())
				.andReturn();

		verify(fileUpdateService).saveData();
		assertThat(fragments(result)).containsExactly("fragments/Common :: SaveButton");
		assertThat(trigger(result)).contains("success").contains("All Data Saved Successfully");
	}

	@Test
	void saveLedgerFailure() throws Exception {
		doThrow(new IllegalStateException("disk full")).when(fileUpdateService).saveData();

		MvcResult result = mvc.perform(htmxPost("/ledger"))
				.andExpect(status().isOk())
				.andReturn();

		assertThat(trigger(result)).contains("error").contains("disk full");
	}

	@Test
	void reloadSuccess() throws Exception {
		when(modelBuilderService.isLedgerReadOnly()).thenReturn(false);

		MvcResult result = mvc.perform(htmxPost("/reload"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("today", LocalDate.now()))
				.andReturn();

		verify(fileUpdateService).reloadFiles();
		assertThat(trigger(result)).contains("Files Reloaded Successfully");
		assertThat(fragments(result)).hasSize(6).first().isEqualTo("fragments/Common :: RefreshButton");
	}

	@Test
	void reloadLeavesLedgerReadOnly() throws Exception {
		when(modelBuilderService.isLedgerReadOnly()).thenReturn(true);

		MvcResult result = mvc.perform(htmxPost("/reload")).andExpect(status().isOk()).andReturn();

		assertThat(trigger(result)).contains("Failed to load Ledger");
	}

	@Test
	void reloadFailure() throws Exception {
		doThrow(new IllegalStateException("bad file")).when(fileUpdateService).reloadFiles();

		MvcResult result = mvc.perform(htmxPost("/reload")).andExpect(status().isOk()).andReturn();

		assertThat(trigger(result)).contains("Reload All Files failed");
	}
}
