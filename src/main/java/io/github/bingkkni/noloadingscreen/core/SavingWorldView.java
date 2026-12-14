package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

/** 单人同步保存期间保留旧世界画面。 */
public final class SavingWorldView {
	private static @Nullable OutgoingWorld outgoing;
	private static boolean ownsPlaceholder;

	private SavingWorldView() {}

	static boolean retains(final ClientLevel level) {
		return outgoing != null && outgoing.level() == level;
	}

	// 断开销毁世界前捕获当前单人场景快照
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

	// 将捕获的旧世界装入占位场景并启动保存等待帧循环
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
		return ClientUi.isSavingScreen(screen);
	}

	// 保存结束后卸载占位场景并在 finally 释放保存策略与等待循环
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
