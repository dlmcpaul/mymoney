package com.hz.mymoney.ui.utilities;

import com.hz.mymoney.ui.models.MonthlyIncomeExpense;
import com.hz.mymoney.ui.models.NetAssetLiabilityPosition;
import com.hz.mymoney.ui.models.ScheduledTransaction;
import com.hz.mymoney.ui.models.support.Menu;
import com.hz.mymoney.ui.services.ModelBuilderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.time.LocalDate;
import java.util.List;

import static com.hz.mymoney.configuration.AccountConstants.IMPUTATION_ACCOUNT;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PageSupportTests {

	private Model model;
	private ModelBuilderService service;
	private NetAssetLiabilityPosition position;
	private List<ScheduledTransaction> scheduled;
	private MonthlyIncomeExpense monthly;

	@BeforeEach
	void setUp() {
		model = new ExtendedModelMap();
		service = mock(ModelBuilderService.class);
		position = mock(NetAssetLiabilityPosition.class);
		scheduled = List.of(mock(ScheduledTransaction.class));
		monthly = mock(MonthlyIncomeExpense.class);
		when(service.createCurrentPosition()).thenReturn(position);
		when(service.getScheduledTransactions()).thenReturn(scheduled);
		when(service.createMonthlyIncomeExpense(any(LocalDate.class))).thenReturn(monthly);
	}

	@Test
	void populateCurrentPositionAddsPositionFromService() {
		PageSupport.populateCurrentPosition(model, service);

		assertSame(position, model.getAttribute("currentPosition"));
		verify(service).createCurrentPosition();
	}

	@Test
	void populateScheduledTransactionsAddsListFromService() {
		PageSupport.populateScheduledTransactions(model, service);

		assertSame(scheduled, model.getAttribute("scheduledTransactions"));
	}

	@Test
	void populateMonthlyIncomeExpenseUsesGivenDate() {
		LocalDate date = LocalDate.of(2024, 3, 15);

		PageSupport.populateMonthlyIncomeExpense(model, service, date);

		assertEquals(date, model.getAttribute("pnlDate"));
		assertSame(monthly, model.getAttribute("monthlyChange"));
		verify(service).createMonthlyIncomeExpense(date);
	}

	@Test
	void populateDefaultPageModelDataAddsAllPageAttributes() {
		when(service.isLedgerReadOnly()).thenReturn(true);
		LocalDate before = LocalDate.now().withDayOfMonth(1);

		PageSupport.populateDefaultPageModelData(model, service);

		LocalDate after = LocalDate.now().withDayOfMonth(1);
		assertEquals(Boolean.TRUE, model.getAttribute("readOnlyLedger"));
		assertSame(position, model.getAttribute("currentPosition"));
		assertSame(scheduled, model.getAttribute("scheduledTransactions"));
		assertSame(monthly, model.getAttribute("monthlyChange"));
		LocalDate pnlDate = (LocalDate) model.getAttribute("pnlDate");
		assertNotNull(pnlDate);
		assertEquals(1, pnlDate.getDayOfMonth());
		assertTrue(pnlDate.equals(before) || pnlDate.equals(after));
		verify(service).createMonthlyIncomeExpense(pnlDate);
	}

	@Test
	void populateDefaultPageModelDataReportsWritableLedger() {
		when(service.isLedgerReadOnly()).thenReturn(false);

		PageSupport.populateDefaultPageModelData(model, service);

		assertEquals(Boolean.FALSE, model.getAttribute("readOnlyLedger"));
	}

	@Test
	void populateDefaultModelDataAddsVersionTodayAndFrankingAccount() {
		LocalDate before = LocalDate.now();

		PageSupport.populateDefaultModelData(model, "1.2.3");

		LocalDate after = LocalDate.now();
		assertEquals("1.2.3", model.getAttribute("releaseVersion"));
		LocalDate today = (LocalDate) model.getAttribute("today");
		assertNotNull(today);
		assertTrue(today.equals(before) || today.equals(after));
		assertEquals(IMPUTATION_ACCOUNT, model.getAttribute("defaultFrankingAccount"));
		verifyNoInteractions(service);
	}

	@Test
	void populateDefaultModelDataAcceptsNullVersion() {
		PageSupport.populateDefaultModelData(model, null);

		assertTrue(model.containsAttribute("releaseVersion"));
		assertNull(model.getAttribute("releaseVersion"));
	}

	@Test
	@SuppressWarnings("unchecked")
	void menuListHasEveryPageInOrder() {
		PageSupport.populateDefaultModelData(model, "v");

		List<Menu> menus = (List<Menu>) model.getAttribute("menuList");
		assertNotNull(menus);
		assertEquals(List.of("Home", "Accounts", "Equity", "Investments", "NetWorth", "Superannuation", "Scheduled", "Forecast", "Tax", "Trends"),
				menus.stream().map(Menu::getCode).toList());
		assertEquals(List.of("", "accounts", "equity", "investments", "net-worth", "super", "scheduled", "forecast", "tax", "trends"),
				menus.stream().map(Menu::getUri).toList());
		assertEquals(List.of("Dashboard", "Accounts", "Equity", "Investments", "Net Worth", "Superannuation", "Scheduled", "Forecast", "Taxation", "Trends"),
				menus.stream().map(Menu::getText).toList());
	}

	@Test
	@SuppressWarnings("unchecked")
	void menuListIsSharedAndUnmodifiable() {
		Model other = new ExtendedModelMap();
		PageSupport.populateDefaultModelData(model, "a");
		PageSupport.populateDefaultModelData(other, "b");

		List<Menu> menus = (List<Menu>) model.getAttribute("menuList");
		assertNotNull(menus);
		assertSame(menus, other.getAttribute("menuList"));
		assertThrows(UnsupportedOperationException.class, () -> menus.add(new Menu("X", "x", "X")));
	}

	@Test
	void isUtilityClassWithPrivateConstructor() throws Exception {
		assertTrue(Modifier.isFinal(PageSupport.class.getModifiers()));
		Constructor<PageSupport> constructor = PageSupport.class.getDeclaredConstructor();
		assertTrue(Modifier.isPrivate(constructor.getModifiers()));
		constructor.setAccessible(true);
		assertNotNull(constructor.newInstance());
	}
}
