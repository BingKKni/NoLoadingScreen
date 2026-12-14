package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.PlayerAnimation;
import net.minecraft.client.player.LocalPlayer;

/** 占位交接前后延续披风物理状态。 */
public final class CapeContinuity {
	private static CapeState.Snapshot pending;
	private static Object simulation;
	private static float yaw;

	private CapeContinuity() {}

	public static void capture(final LocalPlayer player) {
		if (player == null) return;
		pending = PlayerAnimation.capeState(player).nls$capture(player.position());
		simulation = WaveyCapesCompatibility.capture(player);
		yaw = player.yBodyRot;
	}

	public static void restore(final LocalPlayer player, final boolean finalPosition) {
		if (pending == null || player == null) return;
		PlayerAnimation.capeState(player).nls$restore(pending, player.position(), player.yBodyRot - yaw);
		WaveyCapesCompatibility.restore(player, simulation);
		if (finalPosition) clear();
	}

	public static void clear() {
		pending = null;
		simulation = null;
	}
}
