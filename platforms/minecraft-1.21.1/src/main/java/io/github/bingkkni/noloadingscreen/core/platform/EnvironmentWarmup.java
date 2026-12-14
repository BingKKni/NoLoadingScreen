package io.github.bingkkni.noloadingscreen.core.platform;

/** 1.21.1 首次进服需预热的类名表（仅解析类不触发初始化）。 */
public final class EnvironmentWarmup {
	private EnvironmentWarmup() {}

	public static String[] types() {
		return new String[]{
			"net.minecraft.world.item.alchemy.PotionBrewing",
			"net.minecraft.client.renderer.FogRenderer",
			"net.minecraft.client.multiplayer.LevelLoadStatusManager"
		};
	}
}
