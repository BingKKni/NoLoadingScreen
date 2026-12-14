package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 26.1 世界提取钩子：放行占位玩家实体并补充本地破坏碎屑粒子。 */
@Mixin(LevelRenderer.class)
public abstract class LevelExtractorMixin {
	// 仅占位拥有的本地玩家跳过区块网格可见性检查，保留原版相机与视锥裁剪
	@WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE", target =
		"Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiledAndVisible(Lnet/minecraft/core/BlockPos;)Z"))
	private boolean nls$showLocalPlayerWithoutTerrain(final LevelRenderer renderer, final BlockPos pos,
		final Operation<Boolean> original, @Local final Entity entity) {
		return entity instanceof LocalPlayer player
			&& PlaceholderWorld.owns(player)
			|| original.call(renderer, pos);
	}

	// 在调用点追加本地碎屑粒子提取，避开空粒子引擎早退优化跳过被调方钩子
	@WrapOperation(method = "extractLevel", at = @At(value = "INVOKE", target =
		"Lnet/minecraft/client/particle/ParticleEngine;extract(Lnet/minecraft/client/renderer/state/level/ParticlesRenderState;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/Camera;F)V"))
	private void nls$extractLocalDebris(final ParticleEngine engine, final ParticlesRenderState state, final Frustum frustum,
		final Camera camera, final float partialTick, final Operation<Void> original) {
		original.call(engine, state, frustum, camera, partialTick);
		PlaceholderBlockEffects.extract(engine, camera, debris -> state.add(
			debris.extractRenderState(frustum, camera, PlaceholderWorld.localPartialTick(partialTick))));
	}
}
