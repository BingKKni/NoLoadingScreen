package io.github.bingkkni.noloadingscreen.compat.mixin;

import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import net.minecraft.client.renderer.culling.ClippingHelper;
import net.minecraft.client.renderer.entity.EntityRendererManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Requests brief visibility grace before EntityCulling's culling check on retained entities. */
@Mixin(value = EntityRendererManager.class, priority = 900)
public abstract class RetainedEntityVisibilityMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"))
	private <E extends Entity> void nls$requestEntityVisibilityGrace(
		final E entity,
		final ClippingHelper frustum,
		final double camX,
		final double camY,
		final double camZ,
		final CallbackInfoReturnable<Boolean> cir
	) {
		EntityCullingCompatibility.prepareEntity(entity);
	}
}
