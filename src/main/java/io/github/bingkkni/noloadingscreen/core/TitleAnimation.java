package io.github.bingkkni.noloadingscreen.core;

/** Retained title timeline with fractional-tick precision so clamping never jumps opacity. */
public record TitleAnimation(int fadeIn, int stay, int fadeOut, double remaining) {
	public static final int DEFAULT_FADE_IN = 10;
	public static final int DEFAULT_STAY = 70;
	public static final int DEFAULT_FADE_OUT = 20;

	public static TitleAnimation limit(
		final double remaining, final int fadeIn, final int stay, final int fadeOut, final float partialTick
	) {
		int limitedFadeIn = Math.min(fadeIn, DEFAULT_FADE_IN);
		int limitedStay = Math.min(stay, DEFAULT_STAY);
		int limitedFadeOut = Math.min(fadeOut, DEFAULT_FADE_OUT);
		if (fadeIn == limitedFadeIn && stay == limitedStay && fadeOut == limitedFadeOut) {
			return new TitleAnimation(fadeIn, stay, fadeOut, remaining);
		}
		double time = Math.max(0.0, remaining - partialTick);
		double fadeInEnd = (double) stay + fadeOut;
		if (time > fadeInEnd && fadeIn > 0) {
			double remainingFraction = Math.clamp((time - fadeInEnd) / fadeIn, 0.0, 1.0);
			time = remainingFraction * limitedFadeIn + limitedStay + limitedFadeOut;
		} else if (time > fadeOut) {
			time = Math.min(time - fadeOut, limitedStay) + limitedFadeOut;
		} else {
			time = fadeOut > 0 ? time / fadeOut * limitedFadeOut : 0.0;
		}
		return new TitleAnimation(limitedFadeIn, limitedStay, limitedFadeOut, time + partialTick);
	}

	public int ticks() {
		return (int) Math.ceil(remaining);
	}

	public double remainingAtTick(final int ticks) {
		return ticks + (remaining - ticks());
	}

	public int alpha(final int ticks, final float partialTick) {
		double time = remainingAtTick(ticks) - partialTick;
		double opacity = 1.0;
		if (time > stay + fadeOut && fadeIn > 0) {
			opacity = (fadeIn + stay + fadeOut - time) / fadeIn;
		} else if (time <= fadeOut) {
			opacity = fadeOut > 0 ? time / fadeOut : 0.0;
		}
		return (int) (Math.clamp(opacity, 0.0, 1.0) * 255.0);
	}
}
