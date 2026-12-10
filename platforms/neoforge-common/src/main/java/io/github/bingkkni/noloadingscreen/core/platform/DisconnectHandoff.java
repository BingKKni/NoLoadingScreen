package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import net.minecraft.client.Minecraft;

/** The 1.21 disconnect hosts keep live pointers longer than the scene-installation boundary. */
public final class DisconnectHandoff {
	private DisconnectHandoff() {}

	/**
	 * Called only for a saving scene, after vanilla captured its registry-reversion
	 * decision and fired logout/unload events. gameMode is already null. Relinquish the other
	 * live fields without detaching meshes; shared adoption still requires a genuinely empty
	 * client binding. Vanilla retains its own final assignments, engine cleanup and registry call.
	 */
	public static void releaseLiveFields(Minecraft client) {
		if (!NoLoadingScreenConfig.effective().singleplayerSave()) return;
		client.level = null;
		client.player = null;
	}
}
