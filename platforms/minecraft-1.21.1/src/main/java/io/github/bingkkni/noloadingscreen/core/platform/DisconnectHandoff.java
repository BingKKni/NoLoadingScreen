package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import net.minecraft.client.Minecraft;

/** 1.21.1 断连保存阶段提前释放 level/player 以衔接保存视图。 */
public final class DisconnectHandoff {
	private DisconnectHandoff() {}

	public static void releaseLiveFields(final Minecraft client) {
		if (!NoLoadingScreenConfig.effective().singleplayerSave()) return;
		client.level = null;
		client.player = null;
	}
}
