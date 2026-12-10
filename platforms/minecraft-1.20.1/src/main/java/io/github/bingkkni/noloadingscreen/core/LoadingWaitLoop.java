package io.github.bingkkni.noloadingscreen.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Timer;
import net.minecraft.client.gui.screens.Screen;

/** Local-only frame pump for vanilla's synchronous resource, server boot, and save waits (1.18.2 - 1.20.1). */
public final class LoadingWaitLoop {
	private static Timer clock;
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
		if (depth > 0 && --depth == 0) clock = null;
	}

	public static boolean active() {
		return depth > 0;
	}

	public static float partialTick(final float vanilla) {
		return clock != null ? clock.partialTick : vanilla;
	}

	/** Dispatches polled client-thread input inline during local waits without breaking other mods. */
	public static void dispatchInput(final Minecraft minecraft, final Runnable input, final Operation<Void> original) {
		if (pollingInput && minecraft.isSameThread()) input.run();
		else original.call(minecraft, input);
	}

	public static void frameIfDue(final Minecraft minecraft) {
		if (ClientRuntime.millis() >= nextFrameMs) frame(minecraft);
	}

	public static void frame(final Minecraft minecraft) {
		if (!active() || drawing) return;
		drawing = true;
		nextFrameMs = ClientRuntime.millis() + 16L;
		pollingInput = true;
		try {
			WaitFrame.pollEvents(minecraft);
			if (minecraft.getWindow().shouldClose()) minecraft.stop();
			NoLoadingScreen.tryResourcePlaceholder();
			WorldPreload.pump(minecraft);
			long now = ClientRuntime.millis();
			int ticks = clock != null ? Math.min(10, WaitFrame.advance(clock, now)) : 0;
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
			WaitFrame.draw(minecraft, PlaceholderWorld.active());
		} finally {
			pollingInput = false;
			drawing = false;
		}
	}
}
