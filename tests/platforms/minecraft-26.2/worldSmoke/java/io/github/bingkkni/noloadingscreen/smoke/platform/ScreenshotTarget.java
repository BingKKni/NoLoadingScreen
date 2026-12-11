package io.github.bingkkni.noloadingscreen.smoke.platform;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;

public final class ScreenshotTarget {
	private ScreenshotTarget() {}

	public static RenderTarget get(final Minecraft client) {
		return client.gameRenderer.mainRenderTarget();
	}
}
