package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.Minecraft;

/** 26.3 异常吞帧后归还窗口交换链表面（GPU 类型迁入 renderpearl 包）。 */
public final class FrameSurface {
	private FrameSurface() {}

	// 若交换链图像仍处于已获取状态，则补做 blit 与 present 防止窗口永久卡死
	public static boolean handBack(final Minecraft minecraft) {
		GpuSurface surface = minecraft.windowSurface();
		if (!surface.isAcquired()) {
			return true;
		}

		try {
			// present 前必须先执行 blit 拷贝主渲染目标，否则拒绝提交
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
