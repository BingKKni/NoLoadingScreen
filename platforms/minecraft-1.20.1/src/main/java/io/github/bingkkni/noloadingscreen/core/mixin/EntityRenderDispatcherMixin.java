package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 为实体渲染分离占位与真实世界的 partialTick 插值时钟。 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
	// 按实体所属世界返回对应的渲染插值因子
	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private <E extends Entity> float nls$splitEntityClock(
		final float partialTick,
		final E entity,
		final double x,
		final double y,
		final double z,
		final float rotationYaw,
		final float originalPartialTick,
		final PoseStack poseStack,
		final MultiBufferSource buffer,
		final int packedLight
	) {
		return PlaceholderWorld.entityPartialTick(entity, partialTick);
	}
}
