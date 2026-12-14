package io.github.bingkkni.noloadingscreen.core.platform;

/** 26.1+ 首次进服需要预加载而不初始化的环境类列表。 */
public final class EnvironmentWarmup {
	private EnvironmentWarmup() {}
	public static String[] types() {
		return new String[]{"net.minecraft.world.attribute.EnvironmentAttributeSystem", "net.minecraft.world.attribute.WeatherAttributes",
			"net.minecraft.world.item.alchemy.PotionBrewing", "net.minecraft.world.level.chunk.PalettedContainerFactory"};
	}
}
