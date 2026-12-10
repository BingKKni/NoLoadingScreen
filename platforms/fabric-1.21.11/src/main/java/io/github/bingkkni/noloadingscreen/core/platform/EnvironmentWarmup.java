package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.WeatherAttributes;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.level.chunk.PalettedContainerFactory;

/** 1.21.11 Fabric first-join classes resolved via remappable class literals without initialization. */
public final class EnvironmentWarmup {
	private EnvironmentWarmup() {}

	public static String[] types() {
		return new String[]{
			EnvironmentAttributeSystem.class.getName(),
			WeatherAttributes.class.getName(),
			PotionBrewing.class.getName(),
			PalettedContainerFactory.class.getName()
		};
	}
}
