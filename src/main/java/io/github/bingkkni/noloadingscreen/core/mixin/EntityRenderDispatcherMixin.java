package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 按实体归属拆分占位与真实场景的插值时钟。 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
	// 替换实体渲染提取使用的 partialTick
	@ModifyVariable(method = "extractEntity", at = @At("HEAD"), argsOnly = true)
	private float nls$splitEntityClock(final float partialTick, final Entity entity, final float originalPartialTick) {
		return PlaceholderWorld.entityPartialTick(entity, partialTick);
	}
}
