package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.1 占位阶段破坏碎屑粒子的捕获、绘制与清理挂钩。 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
	@Shadow @Final private TextureManager textureManager;

	// 拦截并托管占位阶段的本地破坏粒子
	@Inject(method = "add", at = @At("HEAD"), cancellable = true)
	private void nls$captureLocalDebris(final Particle particle, final CallbackInfo ci) {
		if (PlaceholderBlockEffects.capture((ParticleEngine) (Object) this, particle)) ci.cancel();
	}

	// 关闭光照层前绘制托管的本地碎屑粒子
	@Inject(
		method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LightTexture;turnOffLightLayer()V")
	)
	private void nls$renderLocalDebris(
		final LightTexture lightTexture, final Camera camera, final float partialTick, final CallbackInfo ci
	) {
		PlaceholderBlockEffects.render((ParticleEngine) (Object) this, this.textureManager, camera, partialTick);
	}

	// 粒子引擎清空时同步释放本地碎屑缓存
	@Inject(method = "clearParticles", at = @At("HEAD"))
	private void nls$clearLocalDebris(final CallbackInfo ci) {
		PlaceholderBlockEffects.clearFor((ParticleEngine) (Object) this);
	}
}
