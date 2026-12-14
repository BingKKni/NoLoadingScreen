package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.MinecraftFrameAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;

/** 26.1 同步等待循环的事件轮询、时钟推进与帧绘制封装。 */
public final class WaitFrame {
	private WaitFrame() {}
	public static void pollEvents(Minecraft client) { RenderSystem.pollEvents(); }
	public static int advance(DeltaTracker.Timer clock, long now) {
		int ticks = clock.advanceGameTime(now);
		clock.advanceRealTime(now);
		return ticks;
	}
	public static void draw(Minecraft client, boolean world) { ((MinecraftFrameAccessor) client).nls$renderFrame(world); }
}
