package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.MinecraftFrameAccessor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** runTick(false) is vanilla's frame-only path: no tasks, packets, or gameplay ticks. */
public final class WaitFrame {
	private WaitFrame() {}

	public static void pollEvents(final Minecraft client) {
		GLFW.glfwPollEvents();
	}

	public static int advance(final DeltaTracker.Timer clock, final long now) {
		return clock.advanceTime(now, true);
	}

	public static void draw(final Minecraft client, final boolean world) {
		((MinecraftFrameAccessor) client).nls$runFrame(false);
	}
}
