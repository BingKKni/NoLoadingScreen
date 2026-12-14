package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.item.alchemy.PotionBrewing;

/** Fabric 1.20.1 首次进图预热类清单，通过可重映射类字面量获取类名。 */
public final class EnvironmentWarmup {
	private EnvironmentWarmup() {}

	public static String[] types() {
		return new String[]{
			FogRenderer.class.getName(),
			DimensionSpecialEffects.class.getName(),
			PotionBrewing.class.getName()
		};
	}
}
