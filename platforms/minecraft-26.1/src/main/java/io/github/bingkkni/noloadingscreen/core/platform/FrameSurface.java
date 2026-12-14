package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.Minecraft;

/** 26.1 无独立交换链归还步骤，帧异常由 RenderFrameMixin 经 FrameAbort 回滚。 */
public final class FrameSurface {
	private FrameSurface() {}
	public static boolean handBack(final Minecraft minecraft) { return true; }
}
