package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/** 占位玩家本地动画与披风状态适配（不发网络包）。 */
public final class PlayerAnimation {
	private PlayerAnimation() {}

	public static CapeState capeState(final LocalPlayer player) {
		return (CapeState) player.avatarState();
	}

	// 推进原版 LivingEntity.tick 的挥手进度
	public static void tickSwing(final LocalPlayer player) {
		player.oAttackAnim = player.attackAnim;
		((LivingEntityAccessor) player).nls$updateSwingTime();
	}

	// 判断挥手期间身体是否朝向视角
	public static boolean swinging(final LocalPlayer player) {
		return player.attackAnim > 0.0F;
	}

	// 双参重载仅更新本地挥手动画，不发网络包
	public static void swingAttack(final LocalPlayer player) {
		player.swing(InteractionHand.MAIN_HAND, false);
	}

	public static void swingUse(final LocalPlayer player, final InteractionHand hand) {
		player.swing(hand, false);
	}
}
