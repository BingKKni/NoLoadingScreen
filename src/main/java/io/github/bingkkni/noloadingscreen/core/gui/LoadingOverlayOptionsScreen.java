package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.LoadingScenario;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;

/** 各加载场景覆层显示开关子配置界面。 */
public final class LoadingOverlayOptionsScreen extends ScenarioOptionsScreen {
	public LoadingOverlayOptionsScreen(final Screen lastScreen) {
		super(lastScreen, "options.overlay.title", true);
	}

	@Override
	protected void addScenarioOptions() {
		header("overlay.singleplayer", 36);
		overlay("overlayEnterWorld", 0, 49, LoadingScenario.SINGLEPLAYER_LOAD_WORLD,
			config.overlayEnterWorld, value -> config.overlayEnterWorld = value);
		overlay("overlayCreateWorld", 1, 49, LoadingScenario.SINGLEPLAYER_CREATE_WORLD,
			config.overlayCreateWorld, value -> config.overlayCreateWorld = value);
		overlay("overlayLoadNewDimension", 0, 73, LoadingScenario.SINGLEPLAYER_NEW_DIMENSION,
			config.overlayLoadNewDimension, value -> config.overlayLoadNewDimension = value);
		overlay("overlaySaveWorld", 1, 73, LoadingScenario.SINGLEPLAYER_SAVE_WORLD,
			config.overlaySaveWorld, value -> config.overlaySaveWorld = value);

		header("overlay.multiplayer", 101);
		overlay("overlayJoinServer", 0, 114, LoadingScenario.MULTIPLAYER_JOIN_SERVER,
			config.overlayJoinServer, value -> config.overlayJoinServer = value);
		overlay("overlayLoadNewWorld", 1, 114, LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD,
			config.overlayLoadNewWorld, value -> config.overlayLoadNewWorld = value);
	}

	private void overlay(final String key, final int column, final int y, final LoadingScenario scenario,
		final boolean stored, final Consumer<Boolean> change) {
		boolean active = config.accelerates(scenario);
		toggle(key, column, y, !active || stored, active, change);
	}
}
