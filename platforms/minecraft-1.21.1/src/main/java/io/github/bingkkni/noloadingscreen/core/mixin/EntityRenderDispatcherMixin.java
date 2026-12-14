package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 1.21.1 实体渲染器按占位本地时钟拆分 partialTick。 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
	// 为占位本地实体与保留实体分别选择插值时间步
	@ModifyVariable(method = "render", at = @At("HEAD"), ordinal = 1, argsOnly = true)
	private float nls$splitEntityClock(final float partialTick, final Entity entity) {
		return PlaceholderWorld.entityPartialTick(entity, partialTick);
	}
}
