package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 26.3 fades sections in; the visibility test carries the fade duration along. */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
	@WrapOperation(
		method = "isEntityVisible",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiledAndVisible(Lnet/minecraft/core/BlockPos;J)Z"
		)
	)
	private boolean nls$showLocalPlayerWithoutTerrain(
		final LevelRenderer renderer, final BlockPos pos, final long fadeDuration,
		final Operation<Boolean> original, final Entity entity, final Frustum frustum,
		final double camX, final double camY, final double camZ
	) {
		return entity instanceof LocalPlayer player
			&& (PlaceholderWorld.owns(player) || ImmersiveLoading.showsLocalPlayerWithoutTerrain(player))
			|| original.call(renderer, pos, fadeDuration);
	}

	@WrapOperation(
		method = "extract",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/particle/ParticleEngine;extract(Lnet/minecraft/client/renderer/state/level/ParticlesRenderState;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/Camera;F)V"
		)
	)
	private void nls$extractLocalDebris(
		final ParticleEngine engine, final ParticlesRenderState state, final Frustum frustum,
		final Camera camera, final float partialTick, final Operation<Void> original
	) {
		original.call(engine, state, frustum, camera, partialTick);
		PlaceholderBlockEffects.extract(
			engine,
			camera,
			debris -> state.add(debris.extractRenderState(frustum, camera, PlaceholderWorld.localPartialTick(partialTick)))
		);
	}
}
