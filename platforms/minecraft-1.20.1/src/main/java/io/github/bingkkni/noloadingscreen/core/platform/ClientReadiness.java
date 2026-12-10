package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.player.LocalPlayer;

/** Pre-1.20.2 client readiness check (LocalPlayer#tick only checks hasChunkAt in vanilla). */
public final class ClientReadiness {
	private ClientReadiness() {}

	public static boolean loaded(final LocalPlayer player) {
		return NoLoadingScreen.isPlayerReady(player);
	}
}
