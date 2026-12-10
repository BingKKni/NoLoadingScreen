package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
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
