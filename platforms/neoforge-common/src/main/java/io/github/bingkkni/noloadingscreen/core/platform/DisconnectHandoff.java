package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import net.minecraft.client.Minecraft;

/** 1.21 断连保存阶段提前释放实时世界引用以衔接保存视图。 */
public final class DisconnectHandoff {
	private DisconnectHandoff() {}

	// 仅在保存视图启用时置空 level/player，保留已编译网格供后续接管
	public static void releaseLiveFields(Minecraft client) {
		if (!NoLoadingScreenConfig.effective().singleplayerSave()) return;
		client.level = null;
		client.player = null;
	}
}
