package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.data.models.coa.Schedule;
import java.math.BigDecimal;
import java.util.List;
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

@WebMvcTest(controllers = ScheduleController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class ScheduleControllerTests extends ControllerTestSupport {

	private static final List<String> FRAGMENTS = List.of(
			"fragments/Account :: BalanceSheet",
			"fragments/Schedules :: ScheduleList (schedules=${scheduledTransactions})",
			"fragments/IncomeExpense :: IncomeExpenseHeader",
			"fragments/IncomeExpense :: IncomeExpenseBody");

	@Test
	void skipSchedule() throws Exception {
		Schedule schedule = mock(Schedule.class);
		when(modelBuilderService.getSchedule("Rent")).thenReturn(Optional.of(schedule));

		MvcResult result = mvc.perform(htmxPost("/schedule/skip").param("scheduleDescription", "Rent"))
				.andExpect(status().isOk())
				.andReturn();

		verify(fileUpdateService).skipSchedule(schedule);
		assertThat(trigger(result)).contains("Schedule Rent Skipped");
		assertThat(fragments(result)).isEqualTo(FRAGMENTS);
	}

	@Test
	void skipUnknownScheduleReportsError() throws Exception {
		when(modelBuilderService.getSchedule("Nope")).thenReturn(Optional.empty());

		MvcResult result = mvc.perform(htmxPost("/schedule/skip").param("scheduleDescription", "Nope"))
				.andExpect(status().isOk())
				.andReturn();

		verify(fileUpdateService, never()).skipSchedule(any());
		assertThat(trigger(result))
				.contains("error")
				.contains("Schedule Nope Not Found")
				.doesNotContain("Skipped");
		assertThat(fragments(result)).isEqualTo(FRAGMENTS);
	}

	@Test
	void skipFailure() throws Exception {
		Schedule schedule = mock(Schedule.class);
		when(modelBuilderService.getSchedule("Rent")).thenReturn(Optional.of(schedule));
		doThrow(new IllegalStateException("locked")).when(fileUpdateService).skipSchedule(schedule);

		MvcResult result = mvc.perform(htmxPost("/schedule/skip").param("scheduleDescription", "Rent"))
				.andExpect(status().isOk())
				.andReturn();

		assertThat(trigger(result)).contains("error").contains("Schedule Rent Failed to Skip locked");
	}

	@Test
	void postScheduleWithAmounts() throws Exception {
		Schedule schedule = mock(Schedule.class);
		when(modelBuilderService.getSchedule("Rent")).thenReturn(Optional.of(schedule));

		MvcResult result = mvc.perform(htmxPost("/schedule/post")
						.param("scheduleDescription", "Rent")
						.param("amounts", "1200.00", "15.5"))
				.andExpect(status().isOk())
				.andReturn();

		verify(fileUpdateService).postSchedule(schedule, List.of(new BigDecimal("1200.00"), new BigDecimal("15.5")));
		assertThat(trigger(result)).contains("Schedule Rent Posted");
		assertThat(fragments(result)).isEqualTo(FRAGMENTS);
	}

	@Test
	void postUnknownScheduleReportsError() throws Exception {
		when(modelBuilderService.getSchedule("Nope")).thenReturn(Optional.empty());

		MvcResult result = mvc.perform(htmxPost("/schedule/post")
						.param("scheduleDescription", "Nope")
						.param("amounts", "1200.00"))
				.andExpect(status().isOk())
				.andReturn();

		verify(fileUpdateService, never()).postSchedule(any(), anyList());
		assertThat(trigger(result))
				.contains("error")
				.contains("Schedule Nope Not Found")
				.doesNotContain("Posted");
		assertThat(fragments(result)).isEqualTo(FRAGMENTS);
	}

	@Test
	void postFailure() throws Exception {
		Schedule schedule = mock(Schedule.class);
		when(modelBuilderService.getSchedule("Rent")).thenReturn(Optional.of(schedule));
		doThrow(new IllegalStateException("bad amounts")).when(fileUpdateService).postSchedule(eq(schedule), anyList());

		MvcResult result = mvc.perform(htmxPost("/schedule/post")
						.param("scheduleDescription", "Rent").param("amounts", "1"))
				.andExpect(status().isOk())
				.andReturn();

		assertThat(trigger(result)).contains("Schedule Rent Failed to Post bad amounts");
	}

	@Test
	void postRequiresAmounts() throws Exception {
		mvc.perform(htmxPost("/schedule/post").param("scheduleDescription", "Rent"))
				.andExpect(status().isBadRequest());
	}
}
