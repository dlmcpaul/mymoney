package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.components.ReleaseInfoContributor;
import com.hz.mymoney.ui.services.ModelBuilderService;
import com.hz.mymoney.ui.utilities.PageSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@RequiredArgsConstructor
@Log4j2
public class NetWorthController {
	private final ReleaseInfoContributor release;
	private final ModelBuilderService uiModelBuilderService;

	@GetMapping("/net-worth")
	public String netWorth(Model model) {
		try {
			PageSupport.populateDefaultModelData(model, release.getVersion());
			model.addAttribute("netWorth", uiModelBuilderService.createNetWorthTemplateData());
			model.addAttribute("assetMixData", uiModelBuilderService.createAssetMixData());
			model.addAttribute("liabilityMixData", uiModelBuilderService.createLiabilityMixData());
		} catch (Exception e) {
			log.error("index Page Generation Exception {}", e.getMessage(), e);
		}
		return "NetWorth";
	}
}
