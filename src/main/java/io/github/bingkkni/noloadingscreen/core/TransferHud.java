package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;

/** 跨服重配置期间保留 HUD，并在新世界到达时平滑收尾文字动画。 */
public final class TransferHud {
	private static boolean retained;

	private TransferHud() {}

	public static void retain() {
		retained = true;
	}

	public static boolean retained() {
		return retained;
	}

	// 新世界到达时清理旧服 Boss 栏与 Tab 列表，保留标题与动作栏渐出
	public static void worldArriving(final Minecraft minecraft) {
		if (!retained) return;
		retained = false;
		ClientUi.resetTransferOverlays(minecraft);
		TextEffects effects = ClientUi.hudTextEffects(minecraft);
		if (effects != null) effects.nls$finishTextTransfer();
	}

	// 吞掉进服阶段首个常规标题重置包，避免截断跨服标题
	public static boolean consumeJoinTitleReset(final Minecraft minecraft) {
		TextEffects effects = ClientUi.hudTextEffects(minecraft);
		return effects != null && effects.nls$consumeJoinTitleReset();
	}

	public static void disconnect() {
		retained = false;
	}

	public interface TextEffects {
		void nls$finishTextTransfer();

		boolean nls$consumeJoinTitleReset();
	}
}
