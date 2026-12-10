package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;

/** Samples the actual first-person renderer rather than the outer frame clock. */
public final class PlaceholderHandsSmoke {
	public static int frames;
	public static int fractionalFrames;

	private PlaceholderHandsSmoke() {}

	public static void sample(final float partialTick) {
		if (!PlaceholderWorld.owns(Minecraft.getInstance().player)) return;
		float expected = PlaceholderWorld.localPartialTick(1.0F);
		if (Math.abs(partialTick - expected) > 0.0001F) {
			throw new AssertionError("Placeholder hands used stale frame time: " + partialTick + " expected " + expected);
		}
		frames++;
		if (partialTick > 0.01F && partialTick < 0.99F) fractionalFrames++;
	}
}
