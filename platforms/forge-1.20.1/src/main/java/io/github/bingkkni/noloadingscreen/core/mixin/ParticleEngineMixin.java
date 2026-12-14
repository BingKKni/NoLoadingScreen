package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureManager;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 拦截 Forge 1.18.2–1.20.1 粒子引擎（6 参 Frustum 重载），接管占位破坏粒子。 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
	@Shadow @Final private TextureManager textureManager;

	// 捕获占位阶段生成的方块破坏粒子
	@Inject(method = "add", at = @At("HEAD"), cancellable = true)
	private void nls$capturePlaceholderParticle(final Particle particle, final CallbackInfo ci) {
		if (PlaceholderBlockEffects.capture((ParticleEngine) (Object) this, particle)) {
			ci.cancel();
		}
	}

	// 在 Forge 6 参粒子渲染尾部补绘占位粒子
	@Inject(
		method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;)V",
		at = @At("TAIL"),
		remap = false
	)
	private void nls$renderPlaceholderParticles(
		final PoseStack poseStack,
		final MultiBufferSource.BufferSource bufferSource,
		final LightTexture lightTexture,
		final Camera camera,
		final float partialTick,
		final @Nullable Frustum clippingHelper,
		final CallbackInfo ci
	) {
		PlaceholderBlockEffects.render(
			(ParticleEngine) (Object) this,
			poseStack,
			bufferSource,
			lightTexture,
			camera,
			partialTick,
			this.textureManager
		);
	}

	// 切换世界时清空该引擎缓存的占位粒子
	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$clearPlaceholderParticles(final ClientLevel level, final CallbackInfo ci) {
		PlaceholderBlockEffects.clearFor((ParticleEngine) (Object) this);
	}
}
