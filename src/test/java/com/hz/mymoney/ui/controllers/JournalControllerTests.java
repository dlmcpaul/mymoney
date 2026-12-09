package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.ui.models.inputs.BasicJournalInput;
import com.hz.mymoney.ui.models.inputs.DistributionTypeInput;
import com.hz.mymoney.ui.models.inputs.DividendJournalInput;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.mockito.ArgumentCaptor;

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

@WebMvcTest(controllers = JournalController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class JournalControllerTests extends ControllerTestSupport {

	@Test
	void distributionTypeButton() throws Exception {
		MvcResult result = mvc.perform(htmxGet("/journal/distribution-type").param("button", "capital-gain"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("activeButton", "capital-gain"))
				.andReturn();

		assertThat(fragments(result)).containsExactly("fragments/Journal :: DistributionButtons");
	}

	@Test
	void validBasicJournalIsSaved() throws Exception {
		MvcResult result = mvc.perform(htmxPost("/journal/basic")
						.param("journalDate", "2026-03-15")
						.param("description", "Groceries")
						.param("accounts", "Expenses:Food", "Assets:Bank")
						.param("amounts", "42.50"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("defaultDate", LocalDate.of(2026, 3, 15)))
				.andReturn();

		ArgumentCaptor<BasicJournalInput> saved = ArgumentCaptor.forClass(BasicJournalInput.class);
		verify(fileUpdateService).addNewTransaction(saved.capture());
		assertThat(saved.getValue().getDescription()).isEqualTo("Groceries");
		assertThat(saved.getValue().getAccounts()).containsExactly("Expenses:Food", "Assets:Bank");
		assertThat(saved.getValue().getAmounts()).containsExactly(new BigDecimal("42.50"));
		assertThat(trigger(result)).contains("resetForm").contains("Journal Entry Saved Successfully");
		assertThat(fragments(result)).first().isEqualTo("fragments/Journal :: BasicJournal");
	}

	@Test
	void invalidBasicJournalIsRejected() throws Exception {
		MvcResult result = mvc.perform(htmxPost("/journal/basic")
						.param("journalDate", "2026-03-15")
						.param("accounts", "Expenses:Food", "Assets:Bank")
						.param("amounts", "42.50"))
				.andExpect(status().isOk())
				.andExpect(header().string("HX-Retarget", "#JournalError"))
				.andExpect(header().string("HX-Reswap", "innerHTML"))
				.andReturn();

		verify(fileUpdateService, never()).addNewTransaction(any(BasicJournalInput.class));
		assertThat(trigger(result)).contains("error").contains("Invalid Journal Entry");
		assertThat(fragments(result)).containsExactly("fragments/Common :: JournalError");
	}

	@Test
	void validDividendIsSaved() throws Exception {
		MvcResult result = mvc.perform(htmxPost("/journal/dividend")
						.param("journalDate", "2026-03-15")
						.param("accounts", "Assets:Bank", "Income:Investment:Dividends:Franked", "Income:Imputation:Tax Credit")
						.param("amounts", "100", "100", "42.86"))
				.andExpect(status().isOk())
				.andReturn();

		verify(fileUpdateService).addNewTransaction(any(DividendJournalInput.class));
		assertThat(trigger(result)).contains("Dividend Entry Saved Successfully");
		assertThat(fragments(result)).first().isEqualTo("fragments/Journal :: DividendJournal");
	}

	@Test
	void dividendWithTooFewAccountsIsRejected() throws Exception {
		MvcResult result = mvc.perform(htmxPost("/journal/dividend")
						.param("journalDate", "2026-03-15")
						.param("accounts", "Assets:Bank", "Income:Investment:Dividends:Franked")
						.param("amounts", "100", "100"))
				.andExpect(status().isOk())
				.andExpect(header().string("HX-Retarget", "#JournalError"))
				.andReturn();

		verify(fileUpdateService, never()).addNewTransaction(any(DividendJournalInput.class));
		assertThat(trigger(result)).contains("Invalid Dividend Entry");
	}

	@Test
	void validDistributionIsSaved() throws Exception {
		MvcResult result = mvc.perform(htmxPost("/journal/distribution")
						.param("journalDate", "2026-03-15")
						.param("distributionType", "capital-return")
						.param("accounts", "Assets:Bank", "Assets:Shares:VAS")
						.param("amounts", "250"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("activeButton", "capital-return"))
				.andReturn();

		verify(fileUpdateService).addNewTransaction(any(DistributionTypeInput.class));
		assertThat(trigger(result)).contains("Fund Distribution Entry Saved Successfully");
		assertThat(fragments(result)).first().isEqualTo("fragments/Journal :: DistributionJournal");
	}

	@Test
	void distributionWithUnknownTypeIsRejected() throws Exception {
		MvcResult result = mvc.perform(htmxPost("/journal/distribution")
						.param("journalDate", "2026-03-15")
						.param("distributionType", "bonus")
						.param("accounts", "Assets:Bank", "Assets:Shares:VAS")
						.param("amounts", "250"))
				.andExpect(status().isOk())
				.andExpect(header().string("HX-Retarget", "#JournalError"))
				.andReturn();

		verify(fileUpdateService, never()).addNewTransaction(any(DistributionTypeInput.class));
		assertThat(trigger(result)).contains("Invalid Fund Distribution Entry");
	}
}
