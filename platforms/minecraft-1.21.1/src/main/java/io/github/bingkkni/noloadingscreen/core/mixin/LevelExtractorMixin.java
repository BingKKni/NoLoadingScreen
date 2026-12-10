package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keeps the local player renderable without terrain meshes and splits partialTick for adopted entities (1.21.1). */
@Mixin(LevelRenderer.class)
public abstract class LevelExtractorMixin {
	@WrapOperation(
		method = "renderLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiled(Lnet/minecraft/core/BlockPos;)Z"
		)
	)
	private boolean nls$showLocalPlayerWithoutTerrain(
		final LevelRenderer renderer,
		final BlockPos pos,
		final Operation<Boolean> original,
		@Local final Entity entity
	) {
		return entity instanceof LocalPlayer player
			&& (PlaceholderWorld.owns(player) || ImmersiveLoading.showsLocalPlayerWithoutTerrain(player))
			|| original.call(renderer, pos);
	}

	@ModifyVariable(method = "renderEntity", at = @At("HEAD"), argsOnly = true)
	private float nls$splitRenderedEntityClock(final float partialTick, final Entity entity) {
		return PlaceholderWorld.entityPartialTick(entity, partialTick);
	}
}
