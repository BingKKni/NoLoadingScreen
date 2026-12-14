package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.gui.screens.Screen;

/** NoLoadingScreen 主配置界面。 */
public final class NoLoadingScreenOptionsScreen extends ScenarioOptionsScreen {
	public NoLoadingScreenOptionsScreen(final Screen lastScreen) {
		super(lastScreen, "options.title", false);
	}

	@Override
	protected void addScenarioOptions() {
		header("master", 34);
		toggle("enabled", 0, 47, config.enabled, true, value -> config.enabled = value);
		submenu("loadingOverlay", 1, 47, () -> ClientUi.setScreen(this.minecraft, new LoadingOverlayOptionsScreen(this)));

		header("singleplayer", 73);
		submenu("loadWorld", 0, 86, () -> ClientUi.setScreen(this.minecraft, new LoadWorldOptionsScreen(this)));
		toggle("preloadMode", 1, 86, config.preloadMode, config.loadWorld || config.createWorld, config::setPreloadMode);
		toggle("loadNewDimension", 0, 110, config.loadNewDimension, true, value -> config.loadNewDimension = value);
		toggle("saveWorld", 1, 110, config.saveWorld, true, value -> config.saveWorld = value);

		header("multiplayer", 136);
		toggle("joinServer", 0, 149, config.joinServer, true, value -> config.joinServer = value);
		toggle("loadNewWorld", 1, 149, config.loadNewWorld, true, value -> config.loadNewWorld = value);
	}
}
