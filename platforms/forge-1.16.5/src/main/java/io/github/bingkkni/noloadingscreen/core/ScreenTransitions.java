package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadWorldOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingOverlayOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.DownloadTerrainScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.WorkingScreen;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;

/** Shared screen transition policy on Minecraft 1.16.5. */
public final class ScreenTransitions {
	private ScreenTransitions() {}

	public static boolean isLocalScreen(@Nullable final Screen screen) {
		return screen instanceof LoadingInventoryScreen
			|| screen instanceof LoadingCreativeInventoryScreen
			|| screen instanceof LoadingPauseScreen
			|| screen instanceof ChatScreen
			|| screen instanceof NoLoadingScreenOptionsScreen
			|| screen instanceof LoadWorldOptionsScreen
			|| screen instanceof LoadingOverlayOptionsScreen;
	}

	public static boolean isTerrainOrProgressScreen(@Nullable final Screen screen) {
		return screen instanceof DownloadTerrainScreen
			|| screen instanceof WorldLoadProgressScreen
			|| screen instanceof WorkingScreen;
	}

	/** Preserves mouse grab and held movement keys across seamless world/dimension/subserver transitions. */
	public static boolean keepsTransferInput(@Nullable final Screen incoming) {
		return NoLoadingScreen.acceleratesLoading()
			&& (incoming == null || isTerrainOrProgressScreen(incoming))
			&& (Minecraft.getInstance().level != null || PlaceholderWorld.active());
	}
}
