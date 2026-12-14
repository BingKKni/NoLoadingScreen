package io.github.bingkkni.noloadingscreen.compat.mixin;

import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 在 EntityCulling 裁剪前为保留场景实体续期可见宽限。 */
@Mixin(value = LevelExtractor.class, priority = 900)
public abstract class RetainedEntityVisibilityMixin {
	// 提取实体渲染状态前触发可见宽限
	@Inject(method = "extractEntity", at = @At("HEAD"))
	private void nls$requestEntityVisibilityGrace(
		final Entity entity, final float partialTick, final CallbackInfoReturnable<EntityRenderState> cir
	) {
		EntityCullingCompatibility.prepareEntity(entity);
	}
}
