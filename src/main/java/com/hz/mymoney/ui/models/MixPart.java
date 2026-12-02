package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;
import org.jspecify.annotations.NonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record MixPart(String text, Money amount, Money total, String colour) implements Comparable<MixPart> {
	public int flexSize() {
		return amount.amount().intValue();
	}

	public BigDecimal percentage() {
		return amount.setScale(4, RoundingMode.HALF_UP).amount().divide(total.amount(), RoundingMode.HALF_UP);
	}

	@Override
	public int compareTo(@NonNull MixPart o) {
		return this.flexSize() - o.flexSize();
	}
}
