package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** Local fluid state, transition feedback, and Depth Strider water efficiency (1.18.2 - 1.20.1). */
public final class PlayerEnvironment {
	private PlayerEnvironment() {}

	public static double frictionModifier(final LocalPlayer player) {
		return 1.0;
	}

	public static double airDragModifier(final LocalPlayer player) {
		return 1.0;
	}

	public static double waterMovementEfficiency(final LocalPlayer player) {
		return Math.min(3.0, EnchantmentHelper.getDepthStrider(player)) / 3.0;
	}

	public static double sneakingSpeed(final LocalPlayer player) {
		return net.minecraft.util.Mth.clamp(0.3F + EnchantmentHelper.getSneakingSpeedBonus(player), 0.0F, 1.0F);
	}

	public static void tickInput(final LocalPlayer player, final double sneakScale) {
		player.input.tick(player.isMovingSlowly(), (float) sneakScale);
	}

	public static boolean sampleFluids(final Entity subject) {
		EntityAccessor entity = (EntityAccessor) subject;
		boolean previous = entity.nls$wasTouchingWater();
		boolean touching = subject.updateFluidHeightAndDoFluidPushing(FluidTags.WATER, 0.014D);
		entity.nls$setTouchingWater(touching);
		entity.nls$updateFluidOnEyes();
		if (!previous && touching && !subject.isSpectator()) {
			PlaceholderBlockEffects.splash(subject);
		}
		return touching;
	}
}
