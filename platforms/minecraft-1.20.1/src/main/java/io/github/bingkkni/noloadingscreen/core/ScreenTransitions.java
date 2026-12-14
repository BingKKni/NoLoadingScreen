package io.github.bingkkni.noloadingscreen.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadWorldOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingOverlayOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;

/** 1.18.2–1.20.1 共享界面切换与加载屏压制策略。 */
public final class ScreenTransitions {
	private ScreenTransitions() {}

	public static boolean isLocalScreen(final Screen screen) {
		return screen instanceof LoadingInventoryScreen
			|| screen instanceof LoadingCreativeInventoryScreen
			|| screen instanceof LoadingPauseScreen
			|| screen instanceof ChatScreen
			|| screen instanceof NoLoadingScreenOptionsScreen
			|| screen instanceof LoadWorldOptionsScreen
			|| screen instanceof LoadingOverlayOptionsScreen;
	}

	public static boolean isTerrainLoadingScreen(final Screen screen) {
		return screen instanceof LevelLoadingScreen || screen instanceof ReceivingLevelScreen;
	}

	// 压制保存/地形/连接加载屏并安全绑定占位上下文
	public static void setScreen(final Screen screen, final Operation<Void> original) {
		if (screen instanceof PauseScreen && NoLoadingScreen.openLoadingPauseScreen()) return;
		if (screen instanceof ConnectScreen && !NoLoadingScreen.hidesConnectScreen(screen)) {
			NoLoadingScreen.onScreenChanging(screen);
		}
		boolean hideSaving = SavingWorldView.retainingScene() && SavingWorldView.isSavingScreen(screen);
		boolean hideLoading = NoLoadingScreen.acceleratesLoading()
			&& isTerrainLoadingScreen(screen)
			&& PlaceholderWorld.active();
		boolean hideConnect = NoLoadingScreen.hidesConnectScreen(screen) && PlaceholderWorld.active();
		if ((hideLoading || hideConnect) && isLocalScreen(ClientUi.screen(Minecraft.getInstance()))) {
			return;
		}
		boolean suppressTarget = hideSaving || hideLoading || hideConnect;
		boolean bound = (screen == null || suppressTarget || isLocalScreen(screen)) && PlaceholderWorld.bind();
		try {
			Screen next = suppressTarget && bound ? null : screen;
			if (next == null && !bound && Minecraft.getInstance().level == null) {
				next = NoLoadingScreen.waitingScreen();
			}
			original.call(next);
		} finally {
			// 恢复切屏前的占位世界绑定状态
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// setScreen 入口拦截：同步切屏状态机并在已有真实世界时直接隐藏地形加载屏
	public static Screen intercept(final Screen screen) {
		if (!(screen instanceof ConnectScreen && NoLoadingScreen.hidesConnectScreen(screen))) {
			NoLoadingScreen.onScreenChanging(screen);
		}
		if (isTerrainLoadingScreen(screen)) {
			NoLoadingScreen.markTimeline("Terrain screen requested");
		} else if (screen == null && NoLoadingScreen.timelineActive()) {
			NoLoadingScreen.markTimeline("Loading screen closed");
		}

		if (NoLoadingScreen.acceleratesLoading() && isTerrainLoadingScreen(screen)) {
			if (Minecraft.getInstance().level != null) {
				NoLoadingScreen.markTimeline("Terrain screen suppressed");
				return null;
			}
		}

		return screen;
	}
}
