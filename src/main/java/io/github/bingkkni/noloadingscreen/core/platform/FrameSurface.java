package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.GpuSurface;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.Minecraft;

/** 26.2+ 渲染帧异常吞掉后归还交换链表面，避免窗口冻结。 */
public final class FrameSurface {
	private FrameSurface() {}

	// 若表面已获取则补做 blit 与 present 后归还
	public static boolean handBack(final Minecraft minecraft) {
		GpuSurface surface = minecraft.windowSurface();
		if (!surface.isAcquired()) {
			return true;
		}

		try {
			// present() 之前必须执行 blit
			GpuDevice device = RenderSystem.getDevice();
			surface.blitFromTexture(
				device.createCommandEncoder(),
				minecraft.gameRenderer.mainRenderTarget().getColorTextureView()
			);
			device.createCommandEncoder().submit();
			surface.present();
			return true;
		} catch (Throwable t) {
			NoLoadingScreen.LOGGER.error("Could not hand the window surface back after a failed frame", t);
			return false;
		}
	}
}
