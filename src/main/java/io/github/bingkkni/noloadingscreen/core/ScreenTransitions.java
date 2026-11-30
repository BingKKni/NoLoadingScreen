package io.github.bingkkni.noloadingscreen.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;

/** Shared screen transition policy across loaders and game versions. */
public final class ScreenTransitions {
	private ScreenTransitions() {}

	public static boolean isLocalScreen(final Screen screen) {
		return screen instanceof LoadingInventoryScreen
			|| screen instanceof LoadingCreativeInventoryScreen
			|| screen instanceof LoadingPauseScreen
			|| screen instanceof ChatScreen
			|| screen instanceof NoLoadingScreenOptionsScreen;
	}

	/** Preserves mouse grab and held movement keys while a transient reconfiguration screen flashes past. */
	public static boolean keepsTransferInput() {
		return NoLoadingScreen.shouldKeepEnginesForAdoption()
			&& ClientUi.screen(Minecraft.getInstance()) instanceof ServerReconfigScreen;
	}

	public static void setScreen(final Screen screen, final Operation<Void> original) {
		boolean hideSaving = SavingWorldView.visible() && SavingWorldView.isSavingScreen(screen);
		boolean hideLoading = NoLoadingScreen.acceleratesLoading()
			&& screen instanceof LevelLoadingScreen
			&& PlaceholderWorld.active();
		if (hideLoading && isLocalScreen(ClientUi.screen(Minecraft.getInstance()))) {
			return;
		}
		boolean bound = (screen == null || hideSaving || hideLoading || isLocalScreen(screen)) && PlaceholderWorld.bind();
		try {
			Screen next = (hideSaving || hideLoading) && bound ? null : screen;
			if (next == null && !bound && Minecraft.getInstance().level == null) {
				next = NoLoadingScreen.waitingScreen();
			}
			original.call(next);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	public static Screen intercept(final Screen screen) {
		NoLoadingScreen.onScreenChanging(screen);
		if (screen instanceof LevelLoadingScreen) {
			NoLoadingScreen.markTimeline("Terrain screen requested");
		} else if (screen == null && NoLoadingScreen.timelineActive()) {
			NoLoadingScreen.markTimeline("Loading screen closed");
		}

		if (NoLoadingScreen.acceleratesLoading() && screen instanceof LevelLoadingScreen) {
			if (Minecraft.getInstance().level != null) {
				NoLoadingScreen.markTimeline("Terrain screen suppressed");
				return null;
			}
		}

		return screen;
	}
}
