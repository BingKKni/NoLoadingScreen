package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.SwingStateAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/** 26.3 占位玩家挥臂与披风状态适配（改用 SwingState 与 SwingAnimation）。 */
public final class PlayerAnimation {
	private PlayerAnimation() {}

	public static CapeState capeState(final LocalPlayer player) {
		return (CapeState) player.avatarState();
	}

	// 推进 SwingState 挥臂进度（对应 LivingEntity.baseTick）
	public static void tickSwing(final LocalPlayer player) {
		((LivingEntityAccessor) player).nls$swingState().tick();
	}

	// 判断是否处于挥臂状态，用于同步身体朝向视线
	public static boolean swinging(final LocalPlayer player) {
		return ((SwingStateAccessor) ((LivingEntityAccessor) player).nls$swingState()).nls$animation() > 0.0F;
	}

	public static void swingAttack(final LocalPlayer player) {
		player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
	}

	public static void swingUse(final LocalPlayer player, final InteractionHand hand) {
		player.swing(hand, player.getItemInHand(hand).getInteractAnimation(), false);
	}
}
