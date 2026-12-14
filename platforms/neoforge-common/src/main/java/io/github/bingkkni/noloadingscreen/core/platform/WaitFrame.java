package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.MinecraftFrameAccessor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** 1.21 等待循环单帧绘制桥接（runTick(false) 仅渲染不执行任务或游戏 tick）。 */
public final class WaitFrame {
	private WaitFrame() {}
	public static void pollEvents(Minecraft client) { GLFW.glfwPollEvents(); }
	public static int advance(DeltaTracker.Timer clock, long now) { return clock.advanceTime(now, true); }
	public static void draw(Minecraft client, boolean world) { ((MinecraftFrameAccessor) client).nls$runFrame(false); }
}
