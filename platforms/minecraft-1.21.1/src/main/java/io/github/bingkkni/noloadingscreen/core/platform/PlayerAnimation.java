package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/** Arm swing bookkeeping for the disposable player; animation state only, never a packet. */
public final class PlayerAnimation {
	private PlayerAnimation() {}

	public static void tickSwing(final LocalPlayer player) {
		player.oAttackAnim = player.attackAnim;
		((LivingEntityAccessor) player).nls$updateSwingTime();
	}

	public static boolean swinging(final LocalPlayer player) {
		return player.attackAnim > 0.0F;
	}

	public static void swingAttack(final LocalPlayer player) {
		player.swing(InteractionHand.MAIN_HAND, false);
	}

	public static void swingUse(final LocalPlayer player, final InteractionHand hand) {
		player.swing(hand, false);
	}
}
