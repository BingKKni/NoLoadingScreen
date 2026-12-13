package io.github.bingkkni.noloadingscreen.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;

/** Local-only frame pump for vanilla's synchronous resource and save waits. */
public final class LoadingWaitLoop {
	private static DeltaTracker.Timer clock;
	private static LevelLoadingScreen tickingScreen;
	private static int depth;
	private static boolean pollingInput;
	private static boolean drawing;
	private static long nextFrameMs;

	private LoadingWaitLoop() {}

	public static void begin() {
		if (depth++ == 0) {
			clock = new DeltaTracker.Timer(20.0F, ClientRuntime.millis(), ms -> ms);
			nextFrameMs = 0L;
		}
	}

	public static void end() {
		if (depth > 0 && --depth == 0) clock = null;
	}

	public static boolean active() {
		return depth > 0;
	}

	/** Vanilla ticks a local screen even when the placeholder has hidden it from the UI. */
	public static void beginScreenTick(final Minecraft client, final LevelLoadingScreen screen) {
		if (!active() || ClientUi.screen(client) != null) return;
		// Suppressing setScreen also skips the first layout and its per-screen event registration.
		if (screen.width == 0 && screen.height == 0) {
			ClientUi.initTickScreen(client, screen);
			if (ClientUi.screen(client) != null) return;
		}
		tickingScreen = screen;
		ClientUi.setTickScreen(client, screen);
	}

	public static void endScreenTick(final Minecraft client) {
		if (tickingScreen == null) return;
		if (ClientUi.screen(client) == tickingScreen) ClientUi.setTickScreen(client, null);
		tickingScreen = null;
	}

	public static DeltaTracker renderTime(final DeltaTracker vanilla) {
		return clock != null ? clock : vanilla;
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
			int ticks = Math.min(10, WaitFrame.advance(clock, now));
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
							minecraft.mouseHandler.handleAccumulatedMovement();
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
