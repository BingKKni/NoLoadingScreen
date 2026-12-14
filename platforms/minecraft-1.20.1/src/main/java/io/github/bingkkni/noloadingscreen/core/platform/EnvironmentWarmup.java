package io.github.bingkkni.noloadingscreen.core.platform;

/** 1.18.2–1.20.1 首次进图预热类清单，仅解析不触发类初始化。 */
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
