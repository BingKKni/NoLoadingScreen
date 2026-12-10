package io.github.bingkkni.noloadingscreen.core;

/** Retained title timeline with fractional-tick precision so clamping never jumps opacity. */
public final class TitleAnimation {
	public static final int DEFAULT_FADE_IN = 10;
	public static final int DEFAULT_STAY = 70;
	public static final int DEFAULT_FADE_OUT = 20;

	private final int fadeIn;
	private final int stay;
	private final int fadeOut;
	private final double remaining;

	public TitleAnimation(final int fadeIn, final int stay, final int fadeOut, final double remaining) {
		this.fadeIn = fadeIn;
		this.stay = stay;
		this.fadeOut = fadeOut;
		this.remaining = remaining;
	}

	public int fadeIn() { return this.fadeIn; }
	public int stay() { return this.stay; }
	public int fadeOut() { return this.fadeOut; }
	public double remaining() { return this.remaining; }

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
			double remainingFraction = clamp01((time - fadeInEnd) / fadeIn);
			time = remainingFraction * limitedFadeIn + limitedStay + limitedFadeOut;
		} else if (time > fadeOut) {
			time = Math.min(time - fadeOut, limitedStay) + limitedFadeOut;
		} else {
			time = fadeOut > 0 ? time / fadeOut * limitedFadeOut : 0.0;
		}
		return new TitleAnimation(limitedFadeIn, limitedStay, limitedFadeOut, time + partialTick);
	}

	public int ticks() {
		return (int) Math.ceil(this.remaining);
	}

	public double remainingAtTick(final int ticks) {
		return ticks + (this.remaining - ticks());
	}

	public int alpha(final int ticks, final float partialTick) {
		double time = remainingAtTick(ticks) - partialTick;
		double opacity = 1.0;
		if (time > this.stay + this.fadeOut && this.fadeIn > 0) {
			opacity = (this.fadeIn + this.stay + this.fadeOut - time) / this.fadeIn;
		} else if (time <= this.fadeOut) {
			opacity = this.fadeOut > 0 ? time / this.fadeOut : 0.0;
		}
		return (int) (clamp01(opacity) * 255.0);
	}

	private static double clamp01(final double value) {
		return Math.max(0.0, Math.min(1.0, value));
	}
}
