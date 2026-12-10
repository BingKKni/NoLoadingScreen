package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** Vanilla 1.21.11 fluid sampling without current pushing or gameplay ticks. */
public final class PlayerEnvironment {
	private PlayerEnvironment() {}

	public static double frictionModifier(final LocalPlayer player) {
		return 1.0;
	}

	public static double airDragModifier(final LocalPlayer player) {
		return 1.0;
	}

	public static double waterMovementEfficiency(final LocalPlayer player) {
		return player.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY);
	}

	public static boolean sampleFluids(final Entity subject) {
		EntityAccessor entity = (EntityAccessor) subject;
		boolean previous = entity.nls$wasTouchingWater();
		Vec3 savedMotion = subject.getDeltaMovement();
		entity.nls$fluidHeights().clear();
		boolean touching = subject.updateFluidHeightAndDoFluidPushing(FluidTags.WATER, 0.0D);
		subject.setDeltaMovement(savedMotion);
		entity.nls$setTouchingWater(touching);
		entity.nls$updateFluidOnEyes();
		entity.nls$setEyeInWater(subject.isEyeInFluid(FluidTags.WATER));
		if (!previous && touching && !subject.isSpectator()) {
			PlaceholderBlockEffects.splash(subject);
		}
		return touching;
	}
}
