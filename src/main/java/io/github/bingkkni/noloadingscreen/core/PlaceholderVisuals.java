package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PlayerAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.PlayerAnimation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Visual-only player animation updates during placeholder ticks and pre-load frames. */
public final class PlaceholderVisuals {
	private PlaceholderVisuals() {}

	/** Advances local idle, walk, hand-swap and head/body visuals using resolved motion. */
	public static void tick(final LocalPlayer player, final Vec3 motion) {
		float distance = (float) motion.horizontalDistance();
		player.setDeltaMovement(motion);
		player.tickCount++;
		player.avatarState().tick(player.position(), motion);
		player.avatarState().addWalkDistance(distance * 0.6F);
		player.avatarState().updateBob(player.onGround() && !player.isSwimming() ? Math.min(0.1F, distance) : 0.0F);
		player.walkAnimation.update(Math.min(distance * 4.0F, 1.0F), 0.4F, 1.0F);

		LivingEntityAccessor visuals = (LivingEntityAccessor) player;
		int attackTicks = visuals.nls$attackStrengthTicker();
		visuals.nls$setItemSwapTicker(visuals.nls$itemSwapTicker() + 1);
		visuals.nls$setAttackStrengthTicker(attackTicks + 1);
		trackMainHandItem(player, visuals);
		PlayerAnimation.tickSwing(player);
		if (player.hurtTime > 0) player.hurtTime--;
		followView(player, motion.x, motion.z);
		player.elytraAnimationState.tick();
	}

	/** Aligns head and body yaw immediately to the player's current facing before first render/teleport. */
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
		if (dx * dx + dz * dz > 0.0025000002F) {
			float direction = (float) (Mth.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
			float facingDifference = Math.abs(Mth.wrapDegrees(player.getYRot() - direction));
			bodyTarget = facingDifference > 95.0F ? direction - 180.0F : direction;
		}
		if (PlayerAnimation.swinging(player)) bodyTarget = player.getYRot();
		((LivingEntityAccessor) player).nls$tickHeadTurn(bodyTarget);
		player.yBodyRotO = player.yBodyRot - Mth.wrapDegrees(player.yBodyRot - player.yBodyRotO);
		player.yHeadRotO = player.yHeadRot - Mth.wrapDegrees(player.yHeadRot - player.yHeadRotO);
	}

	private static void trackMainHandItem(final LocalPlayer player, final LivingEntityAccessor visuals) {
		PlayerAccessor snapshot = (PlayerAccessor) player;
		ItemStack last = snapshot.nls$lastItemInMainHand();
		ItemStack current = player.getMainHandItem();
		if (ItemStack.matches(last, current)) return;
		if (!ItemStack.isSameItem(last, current)) visuals.nls$setItemSwapTicker(0);
		snapshot.nls$setLastItemInMainHand(current.copy());
	}
}
