package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.ParticlesRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.11+ 占位阶段破坏碎屑粒子的捕获、提取与清理挂钩。 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
	// 拦截并托管占位阶段的本地破坏粒子
	@Inject(method = "add", at = @At("HEAD"), cancellable = true)
	private void nls$captureLocalDebris(final Particle particle, final CallbackInfo ci) {
		if (PlaceholderBlockEffects.capture((ParticleEngine) (Object) this, particle)) ci.cancel();
	}

	// 将托管的本地碎屑粒子提取到渲染状态列表
	@Inject(method = "extract", at = @At("RETURN"))
	private void nls$extractLocalDebris(final ParticlesRenderState state, final Frustum frustum,
		final Camera camera, final float partialTick, final CallbackInfo ci) {
		PlaceholderBlockEffects.extract((ParticleEngine) (Object) this, camera, debris -> state.add(
			debris.extractRenderState(frustum, camera, io.github.bingkkni.noloadingscreen.core.PlaceholderWorld.localPartialTick(partialTick))));
	}

	// 粒子引擎清空时同步释放本地碎屑缓存
	@Inject(method = "clearParticles", at = @At("HEAD"))
	private void nls$clearLocalDebris(final CallbackInfo ci) {
		PlaceholderBlockEffects.clearFor((ParticleEngine) (Object) this);
	}
}
