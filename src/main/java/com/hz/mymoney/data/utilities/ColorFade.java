package com.hz.mymoney.data.utilities;

import java.awt.*;

public final class ColorFade {
	private final Color start;
	private final Color end;
	private float index;

	public ColorFade(Color start, Color end) {
		this.start = start;
		this.end = end;
		this.index = 1;
	}

	public String fade() {
		float progress = Math.clamp((index-1) / 12, 0.0f, 1.0f);
		index += 2;

		int r = (int) (start.getRed() + progress * (end.getRed() - start.getRed()));
		int g = (int) (start.getGreen() + progress * (end.getGreen() - start.getGreen()));
		int b = (int) (start.getBlue() + progress * (end.getBlue() - start.getBlue()));

		Color result = new Color(r, g, b);
		return String.format("#%02x%02x%02x", result.getRed(), result.getGreen(), result.getBlue());
	}
}
