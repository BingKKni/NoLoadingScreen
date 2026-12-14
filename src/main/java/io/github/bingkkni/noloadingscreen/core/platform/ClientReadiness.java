package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.player.LocalPlayer;

/** 查询原版是否已发送 ServerboundPlayerLoadedPacket。 */
public final class ClientReadiness {
	private ClientReadiness() {}
	public static boolean loaded(final LocalPlayer player) { return player.connection.hasClientLoaded(); }
}
