package com.hz.mymoney.data.utilities;

public final class ColorFade {
	public record Rgb(int r,int g,int b) {}

	private final Rgb start;
	private final Rgb end;
	private float index;

	public ColorFade(Rgb start, Rgb end) {
		this.start = start;
		this.end = end;
		this.index = 1;
	}

	public String fade() {
		float progress = Math.clamp((index-1) / 12, 0.0f, 1.0f);
		index += 2;

		int r = (int) (start.r() + progress * (end.r() - start.r()));
		int g = (int) (start.g() + progress * (end.g() - start.g()));
		int b = (int) (start.b() + progress * (end.b() - start.b()));

		Rgb result = new Rgb(r, g, b);
		return String.format("#%02x%02x%02x", result.r(), result.g(), result.b());
	}
}
