package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
	@Shadow @Final private TextureManager textureManager;

	@Inject(method = "add", at = @At("HEAD"), cancellable = true)
	private void nls$capturePlaceholderParticle(final Particle particle, final CallbackInfo ci) {
		if (PlaceholderBlockEffects.capture((ParticleEngine) (Object) this, particle)) {
			ci.cancel();
		}
	}

	@Inject(
		method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F)V",
		at = @At("TAIL")
	)
	private void nls$renderPlaceholderParticles(
		final PoseStack poseStack,
		final MultiBufferSource.BufferSource bufferSource,
		final LightTexture lightTexture,
		final Camera camera,
		final float partialTick,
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

	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$clearPlaceholderParticles(final ClientLevel level, final CallbackInfo ci) {
		PlaceholderBlockEffects.clearFor((ParticleEngine) (Object) this);
	}
}
