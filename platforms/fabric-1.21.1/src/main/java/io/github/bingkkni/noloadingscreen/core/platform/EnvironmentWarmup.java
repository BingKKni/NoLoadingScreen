package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.item.alchemy.PotionBrewing;

/** 1.21.1 Fabric 首次进服需预热的类名表（通过类字面量支持重映射）。 */
public final class EnvironmentWarmup {
	private EnvironmentWarmup() {}

	public static String[] types() {
		return new String[]{
			PotionBrewing.class.getName(),
			FogRenderer.class.getName(),
			LevelLoadStatusManager.class.getName()
		};
	}
}
