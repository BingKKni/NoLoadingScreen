package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

/** Keeps the outgoing singleplayer scene visible during vanilla's synchronous save wait. */
public final class SavingWorldView {
	private static @Nullable OutgoingWorld outgoing;
	private static boolean ownsPlaceholder;

	private SavingWorldView() {}

	static boolean retains(final ClientLevel level) {
		return outgoing != null && outgoing.level() == level;
	}

	/** Captures the outgoing singleplayer scene before disconnect tears down the world. */
	public static void capture() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		Minecraft minecraft = Minecraft.getInstance();
		NoLoadingScreenConfig config = NoLoadingScreenConfig.beginSaving();
		try {
			outgoing = config.singleplayerSave() && minecraft.getSingleplayerServer() != null
				? OutgoingWorld.capture() : null;
		} catch (RuntimeException | Error failure) {
			outgoing = null;
			NoLoadingScreenConfig.endSaving();
			throw failure;
		}
	}

	public static boolean pending() {
		return outgoing != null;
	}

	public static void install() {
		OutgoingWorld snapshot = outgoing;
		outgoing = null;
		if (snapshot != null) {
			ownsPlaceholder = snapshot.install(false);
			if (ownsPlaceholder) {
				ClientDiagnostics.begin("save");
				LoadingWaitLoop.begin();
			}
		}
	}

	public static boolean saving() {
		return ownsPlaceholder;
	}

	public static boolean retainingScene() {
		return saving() && PlaceholderWorld.active();
	}

	public static boolean visible() {
		return retainingScene() && NoLoadingScreenConfig.savingPolicy().showsOverlay(LoadingScenario.SINGLEPLAYER_SAVE_WORLD);
	}

	public static boolean isSavingScreen(final @Nullable Screen screen) {
		return screen instanceof GenericMessageScreen && ClientUi.savingLevel().equals(screen.getTitle());
	}

	public static void finish() {
		outgoing = null;
		try {
			if (ownsPlaceholder) PlaceholderWorld.uninstall();
		} finally {
			NoLoadingScreenConfig.endSaving();
			if (ownsPlaceholder) LoadingWaitLoop.end();
			ownsPlaceholder = false;
			ClientDiagnostics.end("save");
		}
	}
}
