package io.github.bingkkni.noloadingscreen.core.gui;

import net.minecraft.client.gui.screens.Screen;

/** 单人进入与创建世界子配置界面。 */
public final class LoadWorldOptionsScreen extends ScenarioOptionsScreen {
	public LoadWorldOptionsScreen(final Screen lastScreen) {
		super(lastScreen, "option.loadWorld", true);
	}

	@Override
	protected void addScenarioOptions() {
		toggle("enterWorld", 0, 47, config.loadWorld, true, value -> config.loadWorld = value);
		toggle("createWorld", 1, 47, config.createWorld, true, value -> config.createWorld = value);
	}
}
