package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import net.minecraft.client.Minecraft;

/** Releases live level/player fields at the 1.21.1 disconnect saving boundary. */
public final class DisconnectHandoff {
	private DisconnectHandoff() {}

	public static void releaseLiveFields(final Minecraft client) {
		if (!NoLoadingScreenConfig.effective().singleplayerSave()) return;
		client.level = null;
		client.player = null;
	}
}
