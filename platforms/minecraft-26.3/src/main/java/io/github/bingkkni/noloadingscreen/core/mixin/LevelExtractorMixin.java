package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.client.Camera;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.3 LevelExtractor 钩子：提取前刷光照、保晋升世界并补充本地实体与碎屑。 */
@Mixin(value = LevelExtractor.class, priority = 500)
public abstract class LevelExtractorMixin {
	@Shadow private @Nullable ClientLevel level;

	// 提取世界渲染状态前先冲刷待处理光照队列
	@Inject(method = "extract", at = @At("HEAD"))
	private void nls$commitLightBeforeRegions(final CallbackInfo ci) {
		WorldPreloadPlatform.flushLightBeforeRegions(this.level);
	}

	// 晋升为同一 ClientLevel 实例时跳过重复 setLevel
	@Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
	private void nls$preservePromotedLevel(final @Nullable ClientLevel incoming, final CallbackInfo ci) {
		if (incoming != null && this.level == incoming && WorldPreload.isPromotingLevel(incoming)) {
			ci.cancel();
		}
	}

	// 26.3 区块可见性检查携带淡入时长，仅占位本地玩家跳过缺失网格限制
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
			&& PlaceholderWorld.owns(player)
			|| original.call(renderer, pos, fadeDuration);
	}

	// 在调用点追加本地破坏碎屑粒子提取，避开空粒子引擎早退优化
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
