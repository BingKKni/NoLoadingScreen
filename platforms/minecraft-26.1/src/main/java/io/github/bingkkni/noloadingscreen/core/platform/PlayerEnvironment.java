package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** 26.1 本地流体采样、入水反馈与原生移动属性读取。 */
public final class PlayerEnvironment {
	private PlayerEnvironment() {}
	// 26.1 沿用固定原版系数，无需额外摩擦/风阻倍率
	public static double frictionModifier(LocalPlayer player) { return 1.0; }
	public static double airDragModifier(LocalPlayer player) { return 1.0; }
	public static double waterMovementEfficiency(LocalPlayer player) { return player.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY); }
	// 采样实体水体接触状态并在首次入水时触发水花效果
	public static boolean sampleFluids(Entity subject) {
		EntityAccessor entity = (EntityAccessor) subject;
		boolean previous = entity.nls$wasTouchingWater();
		entity.nls$fluidInteraction().update(subject, true);
		boolean touching = entity.nls$fluidInteraction().isInFluid(FluidTags.WATER);
		entity.nls$setTouchingWater(touching);
		entity.nls$setEyeInWater(subject.isEyeInFluid(FluidTags.WATER));
		if (!previous && touching && !subject.isSpectator()) PlaceholderBlockEffects.splash(subject);
		return touching;
	}
}
