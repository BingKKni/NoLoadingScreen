package io.github.bingkkni.noloadingscreen.compat.mixin;

import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Requests brief visibility grace before EntityCulling's culling check on retained entities. */
@Mixin(value = LevelExtractor.class, priority = 900)
public abstract class RetainedEntityVisibilityMixin {
	@Inject(method = "extractEntity", at = @At("HEAD"))
	private void nls$requestEntityVisibilityGrace(
		final Entity entity, final float partialTick, final CallbackInfoReturnable<EntityRenderState> cir
	) {
		EntityCullingCompatibility.prepareEntity(entity);
	}
}
