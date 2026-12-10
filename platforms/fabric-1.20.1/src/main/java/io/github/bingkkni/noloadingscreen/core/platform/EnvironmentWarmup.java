package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.item.alchemy.PotionBrewing;

/** 1.20.1 Fabric first-join classes resolved via remappable class literals without initialization. */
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
