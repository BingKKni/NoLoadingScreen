package io.github.bingkkni.noloadingscreen.compat.mixin;

import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 为交接保留实体申请 EntityCulling 短暂可见性宽限。 */
@Mixin(value = LevelRenderer.class, priority = 900)
public abstract class RetainedEntityVisibilityMixin {
	// 在 EntityCulling 剔除前标记实体可见性宽限
	@Inject(method = "extractEntity", at = @At("HEAD"))
	private void nls$requestEntityVisibilityGrace(
		final Entity entity, final float partialTick, final CallbackInfoReturnable<EntityRenderState> cir
	) {
		EntityCullingCompatibility.prepareEntity(entity);
	}
}
