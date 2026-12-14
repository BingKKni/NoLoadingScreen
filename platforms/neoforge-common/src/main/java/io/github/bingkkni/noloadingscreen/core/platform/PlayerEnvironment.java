package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** NeoForge 无水流推动的流体采样与占位移动系数适配。 */
public final class PlayerEnvironment {
	private PlayerEnvironment() {}
	// 1.21 原版无摩擦与空气阻力属性，系数固定为 1.0
	public static double frictionModifier(LocalPlayer player) { return 1.0; }
	public static double airDragModifier(LocalPlayer player) { return 1.0; }
	public static double waterMovementEfficiency(LocalPlayer player) { return player.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY); }
	public static boolean sampleFluids(Entity subject) {
		EntityAccessor entity = (EntityAccessor) subject;
		boolean previous = entity.nls$wasTouchingWater();
		// NeoForge 仅在推动路径清空流体高度缓存，此处手动清空防离水后残留浸湿状态
		entity.nls$fluidTypeHeights().clear();
		entity.nls$fluidHeights().clear();
		boolean touching = subject.updateFluidHeightAndDoCanPushEntityFluidPushing(false);
		entity.nls$setTouchingWater(touching);
		entity.nls$updateFluidOnEyes();
		entity.nls$setEyeInWater(subject.isEyeInFluid(FluidTags.WATER));
		if (!previous && touching && !subject.isSpectator()) PlaceholderBlockEffects.splash(subject);
		return touching;
	}
}
