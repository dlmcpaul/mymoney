package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.CashFlowForecast;
import com.hz.mymoney.ui.services.CashFlowForecastService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = ForecastController.class, properties = "spring.thymeleaf.enabled=false")
@Import(ControllerTestSupport.StubViews.class)
class ForecastControllerTests extends ControllerTestSupport {
	private static final String BANK = "Assets:Cash:Bank";
	private static final String ALL = CashFlowForecastService.ALL_CASH_ACCOUNTS;

	@MockitoBean
	private CashFlowForecastService forecastService;

	private final CashFlowForecast forecast = new CashFlowForecast(ALL, LocalDate.now(), LocalDate.now().plusMonths(6),
			new Money("10000"), Money.ZERO, Money.ZERO, LocalDate.now(), Money.ZERO, null, null, List.of(), List.of());

	@BeforeEach
	void stubService() {
		when(forecastService.getCashAccounts()).thenReturn(List.of(BANK, "Assets:Cash:Offset"));
		when(forecastService.createForecast(anyString(), anyInt(), any())).thenReturn(forecast);
		when(forecastService.createChartJson(forecast)).thenReturn("[]");
	}

	@Test
	void defaultsToAllCashAccountsForSixMonths() throws Exception {
		mvc.perform(get("/forecast"))
				.andExpect(status().isOk())
				.andExpect(view().name("Forecast"))
				.andExpect(model().attribute("releaseVersion", VERSION))
				.andExpect(model().attribute("selectedAccount", ALL))
				.andExpect(model().attribute("selectedMonths", 6))
				.andExpect(model().attribute("threshold", new BigDecimal("10000.00")))
				.andExpect(model().attribute("periods", List.of(3, 6, 12)))
				.andExpect(model().attribute("forecast", forecast))
				.andExpect(model().attribute("chartJson", "[]"))
				.andExpect(modelHasKeys("cashAccounts", "allCashAccounts", "menuList", "today"));
		verify(forecastService).createForecast(ALL, 6, new Money("10000.00"));
	}

	@Test
	void usesTheChosenAccountPeriodAndThreshold() throws Exception {
		mvc.perform(get("/forecast").param("account", BANK).param("months", "12").param("threshold", "2500.5"))
				.andExpect(status().isOk())
				.andExpect(model().attribute("selectedAccount", BANK))
				.andExpect(model().attribute("selectedMonths", 12))
				.andExpect(model().attribute("threshold", new BigDecimal("2500.50")));
		verify(forecastService).createForecast(BANK, 12, new Money("2500.50"));
	}

	@Test
	void unknownAccountFallsBackToAllCashAccounts() throws Exception {
		mvc.perform(get("/forecast").param("account", "Expenses:Bills"))
				.andExpect(model().attribute("selectedAccount", ALL));
		verify(forecastService).createForecast(eq(ALL), anyInt(), any());
	}

	@Test
	void allCashAccountsCanBeChosenExplicitly() throws Exception {
		mvc.perform(get("/forecast").param("account", ALL))
				.andExpect(model().attribute("selectedAccount", ALL));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "abc", "4", "0", "-6", "24"})
	void invalidPeriodFallsBackToSixMonths(String months) throws Exception {
		mvc.perform(get("/forecast").param("months", months))
				.andExpect(status().isOk())
				.andExpect(model().attribute("selectedMonths", 6));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "  ", "abc", "-1", "1e20", "NaN"})
	void invalidThresholdFallsBackToTheDefault(String threshold) throws Exception {
		mvc.perform(get("/forecast").param("threshold", threshold))
				.andExpect(status().isOk())
				.andExpect(model().attribute("threshold", new BigDecimal("10000.00")));
	}

	@Test
	void zeroThresholdIsAllowed() throws Exception {
		mvc.perform(get("/forecast").param("threshold", "0"))
				.andExpect(model().attribute("threshold", new BigDecimal("0.00")));
	}

	@Test
	void parsersTrimWhitespace() {
		assertThat(ForecastController.parseMonths(" 3 ")).isEqualTo(3);
		assertThat(ForecastController.parseMonths(null)).isEqualTo(6);
		assertThat(ForecastController.parseThreshold(" 750 ")).isEqualTo(new BigDecimal("750.00"));
		assertThat(ForecastController.parseThreshold(null)).isEqualTo(new BigDecimal("10000.00"));
		assertThat(ForecastController.parseThreshold("1000000000")).isEqualTo(new BigDecimal("1000000000.00"));
	}

	@Test
	void pageStillRendersWhenTheForecastFails() throws Exception {
		when(forecastService.createForecast(anyString(), anyInt(), any())).thenThrow(new IllegalStateException("boom"));

		mvc.perform(get("/forecast"))
				.andExpect(status().isOk())
				.andExpect(view().name("Forecast"))
				.andExpect(model().attribute("releaseVersion", VERSION))
				.andExpect(modelLacksKeys("forecast", "chartJson"));
	}
}
