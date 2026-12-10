package io.github.bingkkni.noloadingscreen.core.platform;

/** Era-specific first-join classes resolved without initializing them (1.18.2 - 1.20.1). */
public final class EnvironmentWarmup {
	private EnvironmentWarmup() {}

	public static String[] types() {
		return new String[]{
			"net.minecraft.client.renderer.FogRenderer",
			"net.minecraft.client.renderer.DimensionSpecialEffects",
			"net.minecraft.world.item.alchemy.PotionBrewing"
		};
	}
}
