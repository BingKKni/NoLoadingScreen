package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PlayerAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.PlayerAnimation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Visual-only player animation updates during placeholder ticks and pre-load frames (1.18.2 - 1.20.1). */
public final class PlaceholderVisuals {
	private PlaceholderVisuals() {}

	public static void tick(final LocalPlayer player, final Vec3 motion) {
		float distance = (float) motion.horizontalDistance();
		player.setDeltaMovement(motion);
		player.tickCount++;
		((PlayerAccessor) player).nls$moveCloak();
		player.walkDistO = player.walkDist;
		player.walkDist += distance * 0.6F;
		player.oBob = player.bob;
		float targetBob = LevelAccess.isOnGround(player) && !player.isSwimming() ? Math.min(0.1F, distance) : 0.0F;
		player.bob += (targetBob - player.bob) * 0.4F;
		PlayerAnimation.updateWalk(player, distance);

		LivingEntityAccessor visuals = (LivingEntityAccessor) player;
		visuals.nls$setAttackStrengthTicker(visuals.nls$attackStrengthTicker() + 1);
		PlayerAnimation.tickSwing(player);
		if (player.hurtTime > 0) player.hurtTime--;
		followView(player, motion.x, motion.z);
	}

	public static void tickIdle(final LocalPlayer player) {
		((PlayerAccessor) player).nls$moveCloak();
		player.walkDistO = player.walkDist;
		player.oBob = player.bob;
		followView(player, 0.0, 0.0);
	}

	public static void resetView(final LocalPlayer player) {
		float yaw = player.getYRot();
		player.yBodyRot = yaw;
		player.yBodyRotO = yaw;
		player.yHeadRot = yaw;
		player.yHeadRotO = yaw;
		player.yRotO = yaw;
		player.xRotO = player.getXRot();
	}

	public static void followView(final LocalPlayer player, final double dx, final double dz) {
		player.yBodyRotO = player.yBodyRot;
		player.yHeadRotO = player.yHeadRot;
		player.yHeadRot = player.getYRot();
		float bodyTarget = player.yBodyRot;
		float sqrDist = (float) (dx * dx + dz * dz);
		if (sqrDist > 0.0025000002F) {
			float direction = (float) (Mth.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
			float facingDifference = Math.abs(Mth.wrapDegrees(player.getYRot() - direction));
			bodyTarget = facingDifference > 95.0F ? direction - 180.0F : direction;
		}
		if (PlayerAnimation.swinging(player)) bodyTarget = player.getYRot();
		((LivingEntityAccessor) player).nls$tickHeadTurn(bodyTarget, sqrDist);
		player.yBodyRotO = player.yBodyRot - Mth.wrapDegrees(player.yBodyRot - player.yBodyRotO);
		player.yHeadRotO = player.yHeadRot - Mth.wrapDegrees(player.yHeadRot - player.yHeadRotO);
	}
}
