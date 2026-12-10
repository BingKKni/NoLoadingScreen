package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.MinecraftFrameAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Timer;
import org.lwjgl.glfw.GLFW;

/** Frame and GLFW event pump for synchronous local-only waits (1.18.2 - 1.20.1). */
public final class WaitFrame {
	private WaitFrame() {}

	public static void pollEvents(final Minecraft client) {
		GLFW.glfwPollEvents();
	}

	public static int advance(final Timer clock, final long now) {
		return clock.advanceTime(now);
	}

	public static void draw(final Minecraft client, final boolean world) {
		((MinecraftFrameAccessor) client).nls$runTick(false);
	}
}
