package com.hz.mymoney.ui.controllers;

import com.hz.mymoney.components.ReleaseInfoContributor;
import com.hz.mymoney.ui.services.FileUpdateService;
import com.hz.mymoney.ui.services.ModelBuilderService;
import com.hz.mymoney.ui.services.PrefillLogicService;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.ViewResolver;
import org.springframework.web.servlet.view.FragmentsRendering;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Shared setup for the controller slice tests. Templates are not rendered: a stub view resolver
 * replaces Thymeleaf so the tests check the controller's view names, fragments, model and HTMX
 * headers without needing fully populated template data.
 */
abstract class ControllerTestSupport {

	static final String VERSION = "1.2.3-test";

	@Autowired
	protected MockMvc mvc;

	@MockitoBean
	protected ReleaseInfoContributor release;

	@MockitoBean
	protected ModelBuilderService modelBuilderService;

	@MockitoBean
	protected FileUpdateService fileUpdateService;

	@MockitoBean
	protected PrefillLogicService prefillLogicService;

	@BeforeEach
	void stubReleaseVersion() {
		when(release.getVersion()).thenReturn(VERSION);
	}

	static MockHttpServletRequestBuilder htmxGet(String url) {
		return get(url).header("HX-Request", "true");
	}

	static MockHttpServletRequestBuilder htmxPost(String url) {
		return post(url).header("HX-Request", "true");
	}

	static List<String> fragments(MvcResult result) {
		View view = Objects.requireNonNull(result.getModelAndView()).getView();
		assertThat(view).isInstanceOf(FragmentsRendering.class);
		return ((FragmentsRendering) view).fragments().stream().map(ControllerTestSupport::viewName).toList();
	}

	// Spring swaps each fragment's name for the resolved View while rendering, so read it back from the stub.
	private static String viewName(ModelAndView fragment) {
		if (fragment.getViewName() != null) {
			return fragment.getViewName();
		}
		return ((StubView) Objects.requireNonNull(fragment.getView())).name();
	}

	// Mocked services return null, which model().attributeExists() treats as missing, so check the keys instead.
	static ResultMatcher modelHasKeys(String... names) {
		return result -> assertThat(Objects.requireNonNull(result.getModelAndView()).getModel()).containsKeys(names);
	}

	static ResultMatcher modelLacksKeys(String... names) {
		return result -> assertThat(Objects.requireNonNull(result.getModelAndView()).getModel()).doesNotContainKeys(names);
	}

	static String trigger(MvcResult result) {
		return result.getResponse().getHeader("HX-Trigger");
	}

	@TestConfiguration
	static class StubViews {
		@Bean
		ViewResolver stubViewResolver() {
			return new StubViewResolver();
		}
	}

	record StubView(String name) implements View {
		@Override
		public String getContentType() {
			return "text/html";
		}

		@Override
		public void render(Map<String, ?> model, @NonNull HttpServletRequest request, HttpServletResponse response) {
			response.setContentType("text/html");
		}
	}

	static final class StubViewResolver implements ViewResolver, Ordered {
		@Override
		public View resolveViewName(@NonNull String viewName, @NonNull Locale locale) {
			return new StubView(viewName);
		}

		@Override
		public int getOrder() {
			return Ordered.HIGHEST_PRECEDENCE;
		}
	}
}
