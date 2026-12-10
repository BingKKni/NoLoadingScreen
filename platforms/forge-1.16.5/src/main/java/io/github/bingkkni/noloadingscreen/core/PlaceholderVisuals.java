package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PlayerEntityAccessor;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.vector.Vector3d;

/** Visual-only player animation updates during placeholder ticks and pre-load frames (1.16.5). */
public final class PlaceholderVisuals {
	private PlaceholderVisuals() {}

	public static void tick(final ClientPlayerEntity player, final Vector3d motion) {
		float distance = MathHelper.sqrt(motion.x * motion.x + motion.z * motion.z);
		player.setDeltaMovement(motion);
		player.tickCount++;
		player.walkDistO = player.walkDist;
		player.oBob = player.bob;
		((PlayerEntityAccessor) player).nls$moveCloak();
		player.walkDist += distance * 0.6F;
		float targetBob = player.isOnGround() && !player.isSwimming() ? Math.min(0.1F, distance) : 0.0F;
		player.bob += (targetBob - player.bob) * 0.4F;

		player.animationSpeedOld = player.animationSpeed;
		float limbTarget = Math.min(distance * 4.0F, 1.0F);
		player.animationSpeed += (limbTarget - player.animationSpeed) * 0.4F;
		player.animationPosition += player.animationSpeed;

		LivingEntityAccessor visuals = (LivingEntityAccessor) player;
		visuals.nls$setAttackStrengthTicker(visuals.nls$attackStrengthTicker() + 1);
		trackMainHandItem(player, visuals);
		player.oAttackAnim = player.attackAnim;
		visuals.nls$updateSwingTime();
		if (player.hurtTime > 0) player.hurtTime--;
		followView(player, motion.x, motion.z);
	}

	public static void resetView(final ClientPlayerEntity player) {
		float yaw = player.yRot;
		player.yBodyRot = yaw;
		player.yBodyRotO = yaw;
		player.yHeadRot = yaw;
		player.yHeadRotO = yaw;
		player.yRotO = yaw;
		player.xRotO = player.xRot;
	}

	public static void followView(final ClientPlayerEntity player, final double dx, final double dz) {
		player.yBodyRotO = player.yBodyRot;
		player.yHeadRotO = player.yHeadRot;
		player.yHeadRot = player.yRot;
		float bodyTarget = player.yBodyRot;
		if (dx * dx + dz * dz > 0.0025000002F) {
			float direction = (float) (MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
			float facingDifference = Math.abs(MathHelper.wrapDegrees(player.yRot - direction));
			bodyTarget = facingDifference > 95.0F ? direction - 180.0F : direction;
		}
		if (player.swinging) bodyTarget = player.yRot;
		((LivingEntityAccessor) player).nls$tickHeadTurn(bodyTarget, 0.0F);
		player.yBodyRotO = player.yBodyRot - MathHelper.wrapDegrees(player.yBodyRot - player.yBodyRotO);
		player.yHeadRotO = player.yHeadRot - MathHelper.wrapDegrees(player.yHeadRot - player.yHeadRotO);
	}

	private static void trackMainHandItem(final ClientPlayerEntity player, final LivingEntityAccessor visuals) {
		PlayerEntityAccessor snapshot = (PlayerEntityAccessor) player;
		ItemStack last = snapshot.nls$lastItemInMainHand();
		ItemStack current = player.getMainHandItem();
		if (ItemStack.matches(last, current)) return;
		if (!last.sameItem(current)) visuals.nls$setAttackStrengthTicker(0);
		snapshot.nls$setLastItemInMainHand(current.copy());
	}
}
