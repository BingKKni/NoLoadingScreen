package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;
import javax.annotation.Nullable;
import net.minecraft.client.entity.player.ClientPlayerEntity;

/** Preserves cape physics across placeholder and world handoffs until final position arrives. */
public final class CapeContinuity {
	@Nullable private static CapeState.Snapshot pending;
	@Nullable private static Object simulation;
	private static float yaw;

	private CapeContinuity() {}

	public static void capture(@Nullable final ClientPlayerEntity player) {
		if (player == null) return;
		pending = ((CapeState) player).nls$capture(player.position());
		simulation = WaveyCapesCompatibility.capture(player);
		yaw = player.yBodyRot;
	}

	public static void restore(@Nullable final ClientPlayerEntity player, final boolean finalPosition) {
		if (pending == null || player == null) return;
		((CapeState) player).nls$restore(pending, player.position(), player.yBodyRot - yaw);
		WaveyCapesCompatibility.restore(player, simulation);
		if (finalPosition) clear();
	}

	public static void clear() {
		pending = null;
		simulation = null;
	}
}
