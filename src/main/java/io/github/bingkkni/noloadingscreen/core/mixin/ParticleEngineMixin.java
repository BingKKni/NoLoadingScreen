package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 捕获占位场景本地破坏粒子并在切世界时清理。 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
	// 拦截并收集占位期产生的本地粒子
	@Inject(method = "add", at = @At("HEAD"), cancellable = true)
	private void nls$captureLocalDebris(final Particle particle, final CallbackInfo ci) {
		if (PlaceholderBlockEffects.capture((ParticleEngine) (Object) this, particle)) ci.cancel();
	}

	// 原版清空粒子时同步清理本地缓存粒子
	@Inject(method = "clearParticles", at = @At("HEAD"))
	private void nls$clearLocalDebris(final CallbackInfo ci) {
		PlaceholderBlockEffects.clearFor((ParticleEngine) (Object) this);
	}
}
