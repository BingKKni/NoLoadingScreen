package io.github.bingkkni.noloadingscreen.core.platform;

/** 1.21.1 first-join classes resolved without initializing them. */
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
