package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.mixin.MinecraftInvoker;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Timer;
import net.minecraft.util.concurrent.ThreadTaskExecutor;

/** Local-only frame pump for vanilla's synchronous resource, server-boot, and save waits (1.16.5). */
public final class LoadingWaitLoop {
	@Nullable private static Timer clock;
	private static int depth;
	private static boolean pollingInput;
	private static boolean drawing;
	private static long nextFrameMs;

	private LoadingWaitLoop() {}

	public static void begin() {
		if (depth++ == 0) {
			clock = new Timer(20.0F, ClientRuntime.millis());
			nextFrameMs = 0L;
		}
	}

	public static void end() {
		if (depth > 0 && --depth == 0) {
			clock = null;
		}
	}

	public static boolean active() {
		return depth > 0;
	}

	public static float partialTick(final float vanillaPartialTick) {
		return clock != null ? clock.partialTick : vanillaPartialTick;
	}

	/** True only while GLFW events are being polled synchronously on the client thread. */
	public static boolean shouldRunPolledInputInline(final ThreadTaskExecutor<?> executor) {
		return pollingInput && executor == Minecraft.getInstance() && executor.isSameThread();
	}

	public static void frameIfDue(final Minecraft minecraft) {
		if (ClientRuntime.millis() >= nextFrameMs) {
			frame(minecraft);
		}
	}

	public static void frame(final Minecraft minecraft) {
		if (!active() || drawing) return;
		drawing = true;
		nextFrameMs = ClientRuntime.millis() + 16L;
		try {
			if (minecraft.getWindow().shouldClose()) {
				minecraft.stop();
			}
			NoLoadingScreen.tryResourcePlaceholder();
			WorldPreload.pump(minecraft);
			long now = ClientRuntime.millis();
			int ticks = clock != null ? Math.min(10, clock.advanceTime(now)) : 0;
			try {
				if (PlaceholderWorld.active()) {
					if (ClientUi.screen(minecraft) == null && ClientUi.overlay(minecraft) == null) {
						PlaceholderWorld.handleSafeKeybinds();
					}
					for (int i = 0; i < ticks; i++) {
						PlaceholderWorld.tick();
						Screen screen = ClientUi.screen(minecraft);
						if (ScreenTransitions.isLocalScreen(screen) && PlaceholderWorld.bind()) {
							try {
								screen.tick();
							} finally {
								PlaceholderWorld.unbind();
							}
						}
					}
					if (PlaceholderWorld.bind()) {
						try {
							minecraft.mouseHandler.turnPlayer();
						} finally {
							PlaceholderWorld.unbind();
						}
					}
				}
			} catch (Throwable failure) {
				PlaceholderWorld.onRenderFailed(failure);
			}
			pollingInput = true;
			try {
				((MinecraftInvoker) minecraft).nls$runTick(false);
			} finally {
				pollingInput = false;
			}
		} finally {
			pollingInput = false;
			drawing = false;
		}
	}
}
