package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.ClientPacketListenerStatusAccessor;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.client.player.LocalPlayer;

/** 1.21.1 tracks terrain readiness through ClientPacketListener's LevelLoadStatusManager. */
public final class ClientReadiness {
	private ClientReadiness() {}

	public static boolean loaded(final LocalPlayer player) {
		if (player == null || player.connection == null) return false;
		LevelLoadStatusManager manager = ((ClientPacketListenerStatusAccessor) player.connection).nls$statusManager();
		return manager != null && manager.levelReady();
	}
}
