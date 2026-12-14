package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/** 1.21.1 占位玩家挥臂与披风状态适配（不发网络包）。 */
public final class PlayerAnimation {
	private PlayerAnimation() {}

	public static CapeState capeState(final LocalPlayer player) {
		return (CapeState) player;
	}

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
