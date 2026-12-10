package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
	@ModifyVariable(method = "render", at = @At("HEAD"), ordinal = 1, argsOnly = true)
	private float nls$splitEntityClock(final float partialTick, final Entity entity) {
		return PlaceholderWorld.entityPartialTick(entity, partialTick);
	}
}
