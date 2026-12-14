package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.ClientPacketListenerStatusAccessor;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.client.player.LocalPlayer;

/** 1.21.1 通过 ClientPacketListener 的 LevelLoadStatusManager 查询地形就绪态。 */
public final class ClientReadiness {
	private ClientReadiness() {}

	public static boolean loaded(final LocalPlayer player) {
		if (player == null || player.connection == null) return false;
		LevelLoadStatusManager manager = ((ClientPacketListenerStatusAccessor) player.connection).nls$statusManager();
		return manager != null && manager.levelReady();
	}
}
