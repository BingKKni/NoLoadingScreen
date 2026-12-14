package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.bingkkni.noloadingscreen.core.mixin.MinecraftEventsAccessor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;

/** 26.3 同步等待帧驱动：改用 pollEvents 轮询 SDL 输入而非清队列的 pumpEvents。 */
public final class WaitFrame {
	private WaitFrame() {}
	public static void pollEvents(Minecraft client) { RenderSystem.pollEvents(((MinecraftEventsAccessor) client).nls$eventHandler()); }
	public static int advance(DeltaTracker.Timer clock, long now) {
		int ticks = clock.advanceGameTime(now);
		clock.advanceRealTime(now);
		return ticks;
	}
	public static void draw(Minecraft client, boolean world) { client.renderFrame(world); }
}
