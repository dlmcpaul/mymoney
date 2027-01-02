package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.components.ReleaseInfoContributor;
import com.hz.mymoney.data.models.Money;
import com.hz.mymoney.ui.models.CashFlowForecast;
import com.hz.mymoney.ui.services.CashFlowForecastService;
import com.hz.mymoney.ui.utilities.PageSupport;
import io.github.wimdeblauwe.htmx.spring.boot.mvc.HxRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import static com.hz.mymoney.configuration.AccountConstants.MINIMUM_LIQUIDITY;
import static com.hz.mymoney.ui.services.CashFlowForecastService.*;

@Controller
@RequestMapping("/forecast")
@RequiredArgsConstructor
@Log4j2
public class ForecastController {
	static final BigDecimal MAXIMUM_THRESHOLD = new BigDecimal("1000000000");

	private final ReleaseInfoContributor release;
	private final CashFlowForecastService forecastService;

	@GetMapping
	public String forecast(@RequestParam(required = false) String account,
						   @RequestParam(required = false) String months,
						   @RequestParam(required = false) String threshold,
						   Model model) {
		buildPage(account, months, threshold, model);
		return "Forecast";
	}

	@HxRequest
	@GetMapping("refresh")
	public String refresh(@RequestParam(required = false) String account,
	                      @RequestParam(required = false) String months,
	                      @RequestParam(required = false) String threshold,
	                      Model model) {
		buildPage(account, months, threshold, model);
		return "Forecast";
	}

	private void buildPage(String account, String months, String threshold, Model model) {
		try {
			PageSupport.populateDefaultModelData(model, release.getVersion());

			List<String> cashAccounts = forecastService.getCashAccounts();
			String selectedAccount = account != null && cashAccounts.contains(account) ? account : ALL_CASH_ACCOUNTS;
			int selectedMonths = parseMonths(months);
			BigDecimal selectedThreshold = parseThreshold(threshold);

			model.addAttribute("cashAccounts", cashAccounts);
			model.addAttribute("allCashAccounts", ALL_CASH_ACCOUNTS);
			model.addAttribute("selectedAccount", selectedAccount);
			model.addAttribute("periods", PERIODS);
			model.addAttribute("selectedMonths", selectedMonths);
			model.addAttribute("threshold", selectedThreshold);

			CashFlowForecast forecast = forecastService.createForecast(selectedAccount, selectedMonths, new Money(selectedThreshold));
			model.addAttribute("forecast", forecast);
			model.addAttribute("chartJson", forecastService.createChartJson(forecast));
		} catch (Exception e) {
			log.error("Forecast Page Generation Exception {}", e.getMessage(), e);
		}
	}

	static int parseMonths(String months) {
		try {
			int value = Integer.parseInt(months == null ? "" : months.trim());
			return PERIODS.contains(value) ? value : DEFAULT_PERIOD;
		} catch (NumberFormatException e) {
			return DEFAULT_PERIOD;
		}
	}

	static BigDecimal parseThreshold(String threshold) {
		BigDecimal fallback = MINIMUM_LIQUIDITY.setScale(2, RoundingMode.HALF_UP);
		if (threshold == null || threshold.isBlank()) {
			return fallback;
		}
		try {
			BigDecimal value = new BigDecimal(threshold.trim());
			if (value.signum() < 0 || value.compareTo(MAXIMUM_THRESHOLD) > 0) {
				return fallback;
			}
			return value.setScale(2, RoundingMode.HALF_UP);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}
}
