package com.hz.mymoney.ui.models;

import com.hz.mymoney.data.models.Money;

import java.util.List;

public record MixData(String title, Money total, List<MixPart> parts) {
}
