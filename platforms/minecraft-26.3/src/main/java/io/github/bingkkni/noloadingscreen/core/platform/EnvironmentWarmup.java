package io.github.bingkkni.noloadingscreen.core.platform;

/** 26.3 首次进服预热类名列表（仅加载类定义，不触发初始化）。 */
public final class EnvironmentWarmup {
	private EnvironmentWarmup() {}
	public static String[] types() {
		// 26.3 客户端已移除 PotionBrewing，其余首次进服预热类保持不变
		return new String[]{"net.minecraft.world.attribute.EnvironmentAttributeSystem", "net.minecraft.world.attribute.WeatherAttributes",
			"net.minecraft.world.level.chunk.PalettedContainerFactory"};
	}
}
