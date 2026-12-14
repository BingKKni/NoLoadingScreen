package io.github.bingkkni.noloadingscreen.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Timer;
import net.minecraft.client.gui.screens.Screen;

/** 1.18.2–1.20.1 同步资源加载、服务端启动与保存等待期间的本地驱帧循环。 */
public final class LoadingWaitLoop {
	private static Timer clock;
	private static int depth;
	private static boolean pollingInput;
	private static boolean drawing;
	private static long nextFrameMs;

	private LoadingWaitLoop() {}

	// 进入可重入等待循环，首次进入时初始化独立 20Hz 时钟
	public static void begin() {
		if (depth++ == 0) {
			clock = new Timer(20.0F, ClientRuntime.millis());
			nextFrameMs = 0L;
		}
	}

	// 退出等待循环，嵌套归零时释放时钟
	public static void end() {
		if (depth > 0 && --depth == 0) clock = null;
	}

	public static boolean active() {
		return depth > 0;
	}

	public static float partialTick(final float vanilla) {
		return clock != null ? clock.partialTick : vanilla;
	}

	// 本地等待轮询期间在主线程内联派发输入，其余场景沿用原调度
	public static void dispatchInput(final Minecraft minecraft, final Runnable input, final Operation<Void> original) {
		if (pollingInput && minecraft.isSameThread()) input.run();
		else original.call(minecraft, input);
	}

	public static void frameIfDue(final Minecraft minecraft) {
		if (ClientRuntime.millis() >= nextFrameMs) frame(minecraft);
	}

	// 推进一帧：轮询事件、泵送预载、更新占位 tick 与视角并渲染画面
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
								// 恢复本地界面 tick 前的绑定状态
								PlaceholderWorld.unbind();
							}
						}
					}
					if (PlaceholderWorld.bind()) {
						try {
							minecraft.mouseHandler.turnPlayer();
						} finally {
							// 恢复鼠标转向前的绑定状态
							PlaceholderWorld.unbind();
						}
					}
				}
			} catch (Throwable failure) {
				PlaceholderWorld.onRenderFailed(failure);
			}
			WaitFrame.draw(minecraft, PlaceholderWorld.active());
		} finally {
			// 复位轮询与重入保护标志
			pollingInput = false;
			drawing = false;
		}
	}
}
