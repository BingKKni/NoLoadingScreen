package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.DirtMessageScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.world.ClientWorld;

/** Keeps the outgoing singleplayer scene visible during vanilla's synchronous save wait (1.16.5). */
public final class SavingWorldView {
	@Nullable private static OutgoingWorld outgoing;
	private static boolean ownsPlaceholder;

	private SavingWorldView() {}

	public static boolean retains(@Nullable final ClientWorld level) {
		return level != null && outgoing != null && outgoing.level() == level;
	}

	public static void capture(@Nullable final Screen screen) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		Minecraft minecraft = Minecraft.getInstance();
		NoLoadingScreenConfig config = NoLoadingScreenConfig.beginSaving();
		try {
			outgoing = config.singleplayerSave()
				&& minecraft.getSingleplayerServer() != null
				&& isSavingScreen(screen)
				? OutgoingWorld.capture()
				: null;
		} catch (RuntimeException | Error failure) {
			outgoing = null;
			NoLoadingScreenConfig.endSaving();
			throw failure;
		}
	}

	public static boolean pending() {
		return outgoing != null;
	}

	public static boolean install() {
		OutgoingWorld snapshot = outgoing;
		outgoing = null;
		if (snapshot != null) {
			ownsPlaceholder = snapshot.install(false);
			if (ownsPlaceholder) {
				ClientDiagnostics.begin("save");
				LoadingWaitLoop.begin();
				return true;
			}
		}
		return false;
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

	public static boolean isSavingScreen(@Nullable final Screen screen) {
		return screen instanceof DirtMessageScreen && ClientUi.savingLevel().equals(screen.getTitle());
	}

	public static void finish() {
		outgoing = null;
		try {
			if (ownsPlaceholder) {
				PlaceholderWorld.uninstall();
			}
		} finally {
			NoLoadingScreenConfig.endSaving();
			if (ownsPlaceholder) {
				LoadingWaitLoop.end();
			}
			ownsPlaceholder = false;
			ClientDiagnostics.end("save");
		}
	}
}
