package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.mixin.LevelLoadingScreenAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/** Vanilla status and progress bar layout without the chunk map rectangle (1.18.2 - 1.20.1). */
public final class LoadingHud {
	private static float smoothedProgress;

	private LoadingHud() {}

	public static void resetSmoothing() {
		smoothedProgress = 0.0F;
	}

	public static @Nullable StoringChunkProgressListener listenerOf(final LevelLoadingScreen screen) {
		return ((LevelLoadingScreenAccessor) screen).nls$progressListener();
	}

	public static void draw(final LoadingCanvas graphics, final @Nullable StoringChunkProgressListener listener) {
		Font font = Minecraft.getInstance().font;
		int center = graphics.guiWidth() / 2;
		if (SavingWorldView.visible()) {
			graphics.centeredText(font, ClientUi.savingLevel(), center, graphics.guiHeight() - 72, 0xFFFFFFFF);
			return;
		}
		int top = graphics.guiHeight() / 2 - (listener != null ? listener.getDiameter() + 27 : 50);
		graphics.centeredText(font, NoLoadingScreen.vanillaLoadingMessage(), center, top, 0xFFFFFFFF);
		if (listener != null) {
			float target = Mth.clamp(listener.getProgress(), 0, 100) / 100.0F;
			smoothedProgress += (target - smoothedProgress) * 0.2F;
			graphics.fill(center - 100, top + 12, center + 100, top + 14, 0xFF000000);
			graphics.fill(center - 100, top + 12, center - 100 + Math.round(smoothedProgress * 200.0F), top + 14, 0xFF00FF00);
		}
	}
}
