package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.ui.services.PrefillLogicService.JournalResult;
import java.util.List;
import java.util.stream.IntStream;

import static com.hz.mymoney.configuration.AccountConstants.SHARE_ACCOUNTS;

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

@WebMvcTest(controllers = SearchController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class SearchControllerTests extends ControllerTestSupport {

	private static final String EMPTY_FROM =
			"fragments/Journal :: AccountInputField (id='from-account', label='From Account', value='', accounts=null, showError=false)";
	private static final String PREFILLED_FROM =
			"fragments/Journal :: AccountInputField (id='from-account', label='From Account', value=${debitAccount}, accounts=null, showError=false)";

	// description search

	@Test
	void singleMatchPrefillsAccounts() throws Exception {
		when(prefillLogicService.smartPreFill("groc"))
				.thenReturn(List.of(new JournalResult("Groceries", "Expenses:Food", "Assets:Bank")));
		when(prefillLogicService.smartPreFillExact("groc")).thenReturn(List.of());

		MvcResult result = mvc.perform(htmxGet("/search/description")
						.param("description", "groc").param("label", "Description").param("id", "desc"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("value", "Groceries"))
				.andExpect(model().attribute("debitAccount", "Expenses:Food"))
				.andExpect(model().attribute("creditAccount", "Assets:Bank"))
				.andExpect(model().attribute("showError", false))
				.andReturn();

		assertThat(fragments(result)).contains(PREFILLED_FROM);
		assertThat(trigger(result)).contains("updateValue").contains("Groceries");
	}

	@Test
	void exactMatchPrefillsWhenFuzzyIsAmbiguous() throws Exception {
		when(prefillLogicService.smartPreFill("Rent")).thenReturn(List.of(
				new JournalResult("Rent", "Expenses:Rent", "Assets:Bank"),
				new JournalResult("Rental Income", "Assets:Bank", "Income:Rent")));
		when(prefillLogicService.smartPreFillExact("Rent"))
				.thenReturn(List.of(new JournalResult("Rent", "Expenses:Rent", "Assets:Bank")));

		MvcResult result = mvc.perform(htmxGet("/search/description")
						.param("description", "Rent").param("label", "Description").param("id", "desc"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("value", "Rent"))
				.andExpect(model().attribute("descriptions", List.of("Rent", "Rental Income")))
				.andExpect(model().attribute("debitAccount", "Expenses:Rent"))
				.andReturn();

		assertThat(fragments(result)).contains(PREFILLED_FROM);
	}

	@Test
	void noMatchShowsErrorAndEmptyAccounts() throws Exception {
		when(prefillLogicService.smartPreFill("zzz")).thenReturn(List.of());
		when(prefillLogicService.smartPreFillExact("zzz")).thenReturn(List.of());

		MvcResult result = mvc.perform(htmxGet("/search/description")
						.param("description", "zzz").param("label", "Description").param("id", "desc"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("value", "zzz"))
				.andExpect(model().attribute("showError", true))
				.andExpect(modelLacksKeys("debitAccount"))
				.andReturn();

		assertThat(fragments(result)).contains(EMPTY_FROM);
	}

	@Test
	void emptyDescriptionSkipsLookup() throws Exception {
		MvcResult result = mvc.perform(htmxGet("/search/description")
						.param("description", "").param("label", "Description").param("id", "desc"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("id", "desc"))
				.andExpect(model().attribute("label", "Description"))
				.andReturn();

		verifyNoInteractions(prefillLogicService);
		assertThat(fragments(result)).containsExactly(
				"fragments/Journal :: DescriptionInputField",
				EMPTY_FROM,
				"fragments/Journal :: AccountInputField (id='to-account', label='To Account', value='', accounts=null, showError=false)");
	}

	// investment search

	@Test
	void investmentSearchAddsSharePrefixOnce() throws Exception {
		when(modelBuilderService.searchAccounts(SHARE_ACCOUNTS + "VA")).thenReturn(List.of(SHARE_ACCOUNTS + "VAS", SHARE_ACCOUNTS + "VAP"));

		MvcResult result = mvc.perform(htmxGet("/search/investment")
						.param("accounts", SHARE_ACCOUNTS + "VA").param("id", "inv").param("label", "Share"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("value", "VA"))
				.andExpect(model().attribute("accounts", hasSize(2)))
				.andExpect(model().attribute("showError", false))
				.andReturn();

		assertThat(fragments(result)).containsExactly("fragments/Journal :: InvestmentAccountInputField");
	}

	@Test
	void investmentSearchSingleMatchFillsValue() throws Exception {
		when(modelBuilderService.searchAccounts(SHARE_ACCOUNTS + "VAS")).thenReturn(List.of(SHARE_ACCOUNTS + "VAS"));

		MvcResult result = mvc.perform(htmxGet("/search/investment")
						.param("accounts", "VAS").param("id", "inv").param("label", "Share"))
				.andExpect(model().attribute("value", SHARE_ACCOUNTS + "VAS"))
				.andReturn();

		assertThat(trigger(result)).contains("updateValue");
	}

	@Test
	void investmentSearchNoMatchShowsError() throws Exception {
		when(modelBuilderService.searchAccounts(anyString())).thenReturn(List.of());

		mvc.perform(htmxGet("/search/investment")
						.param("accounts", "XYZ").param("id", "inv").param("label", "Share"))
				.andExpect(model().attribute("showError", true));
	}

	// account search

	@Test
	void accountSearchSingleMatchCompletesAndClearsList() throws Exception {
		when(prefillLogicService.smartShortcuts("ass:ba")).thenReturn("Assets:Ba");
		when(modelBuilderService.searchAccounts("Assets:Ba")).thenReturn(List.of("Assets:Bank"));
		when(prefillLogicService.smartLookahead(eq("Assets:Ba"), anyList())).thenReturn("Assets:Ba");

		MvcResult result = mvc.perform(htmxGet("/search/account")
						.param("accounts", "ass:ba").param("id", "from-account").param("label", "From"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("value", "Assets:Bank"))
				.andExpect(model().attribute("accounts", List.of()))
				.andExpect(model().attribute("showError", false))
				.andReturn();

		verify(prefillLogicService).smartLookahead(eq("Assets:Ba"), anyList());
		assertThat(fragments(result)).containsExactly("fragments/Journal :: AccountInputField");
	}

	@Test
	void accountSearchCapsSuggestionsAtTwenty() throws Exception {
		List<String> many = IntStream.range(0, 25).mapToObj(i -> "Expenses:Item" + i).toList();
		when(prefillLogicService.smartShortcuts("Expenses")).thenReturn("Expenses");
		when(modelBuilderService.searchAccounts("Expenses")).thenReturn(many);

		mvc.perform(htmxGet("/search/account")
						.param("accounts", "Expenses").param("id", "a").param("label", "A"))
				.andExpect(model().attribute("accounts", hasSize(20)))
				.andExpect(model().attribute("value", "Expenses"));

		verify(prefillLogicService, never()).smartLookahead(anyString(), anyList());
	}

	@Test
	void accountSearchNoMatchShowsError() throws Exception {
		when(prefillLogicService.smartShortcuts("Nothing")).thenReturn("Nothing");
		when(modelBuilderService.searchAccounts("Nothing")).thenReturn(List.of());

		mvc.perform(htmxGet("/search/account")
						.param("accounts", "Nothing").param("id", "a").param("label", "A"))
				.andExpect(model().attribute("showError", true));
	}

	@Test
	void accountSearchBlankInputSkipsLookup() throws Exception {
		mvc.perform(htmxGet("/search/account")
						.param("accounts", "  ").param("id", "a").param("label", "A"))
				.andExpect(model().attribute("accounts", List.of()))
				.andExpect(model().attribute("showError", false));

		verifyNoInteractions(prefillLogicService);
	}
}
