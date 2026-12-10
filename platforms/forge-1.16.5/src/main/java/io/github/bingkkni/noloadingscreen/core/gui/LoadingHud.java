package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.matrix.MatrixStack;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.mixin.WorldLoadProgressScreenAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.AbstractGui;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.chunk.listener.TrackingChunkStatusListener;

/** Draws vanilla loading status text and singleplayer progress bar when loadingOverlay is enabled. */
public final class LoadingHud {
	private static float smoothedProgress;

	private LoadingHud() {}

	public static void resetSmoothing() {
		smoothedProgress = 0.0F;
	}

	@Nullable
	public static TrackingChunkStatusListener trackerOf(@Nullable final WorldLoadProgressScreen screen) {
		return screen == null ? null : ((WorldLoadProgressScreenAccessor) screen).nls$progressListener();
	}

	public static void draw(
		final MatrixStack poseStack,
		final int screenWidth,
		final int screenHeight,
		@Nullable final TrackingChunkStatusListener tracker
	) {
		FontRenderer font = Minecraft.getInstance().font;
		int center = screenWidth / 2;
		if (SavingWorldView.visible()) {
			AbstractGui.drawCenteredString(
				poseStack, font, ClientUi.savingLevel(), center, screenHeight - 72, 0xFFFFFFFF
			);
			return;
		}
		int top = screenHeight / 2 - (tracker != null ? tracker.getDiameter() + 27 : 50);
		AbstractGui.drawCenteredString(
			poseStack, font, NoLoadingScreen.vanillaLoadingMessage(), center, top, 0xFFFFFFFF
		);
		if (tracker != null) {
			float target = MathHelper.clamp(tracker.getProgress() / 100.0F, 0.0F, 1.0F);
			smoothedProgress += (target - smoothedProgress) * 0.2F;
			AbstractGui.fill(poseStack, center - 100, top + 12, center + 100, top + 14, 0xFF000000);
			AbstractGui.fill(
				poseStack,
				center - 100,
				top + 12,
				center - 100 + Math.round(smoothedProgress * 200.0F),
				top + 14,
				0xFF00FF00
			);
		}
	}
}
