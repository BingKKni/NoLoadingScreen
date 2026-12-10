package io.github.bingkkni.noloadingscreen.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Requests brief visibility grace before EntityCulling's culling check on retained entities (1.18.2 - 1.20.1). */
@Mixin(value = LevelRenderer.class, priority = 900)
public abstract class RetainedEntityVisibilityMixin {
	@Inject(method = "renderEntity", at = @At("HEAD"))
	private void nls$requestEntityVisibilityGrace(
		final Entity entity,
		final double camX,
		final double camY,
		final double camZ,
		final float partialTick,
		final PoseStack poseStack,
		final MultiBufferSource bufferSource,
		final CallbackInfo ci
	) {
		EntityCullingCompatibility.prepareEntity(entity);
	}
}
