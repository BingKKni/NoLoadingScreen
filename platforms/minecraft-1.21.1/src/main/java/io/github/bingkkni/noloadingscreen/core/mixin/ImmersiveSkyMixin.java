package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gates cloud mesh pass, sky pass, and frame advancement for 1.21.1 immersive stages. */
@Mixin(LevelRenderer.class)
public abstract class ImmersiveSkyMixin {
	@WrapMethod(method = "renderClouds")
	private void nls$immersiveCloudsPass(
		final PoseStack poseStack,
		final Matrix4f frustumMatrix,
		final Matrix4f projectionMatrix,
		final float partialTick,
		final double camX,
		final double camY,
		final double camZ,
		final Operation<Void> original
	) {
		if (ImmersiveLoading.allowsCloudsPass()) {
			original.call(poseStack, frustumMatrix, projectionMatrix, partialTick, camX, camY, camZ);
		}
	}

	@WrapMethod(method = "renderSky")
	private void nls$immersiveSkyPass(
		final Matrix4f frustumMatrix,
		final Matrix4f projectionMatrix,
		final float partialTick,
		final Camera camera,
		final boolean isFoggy,
		final Runnable skyFogSetup,
		final Operation<Void> original
	) {
		if (ImmersiveLoading.allowsSkyPass()) {
			original.call(frustumMatrix, projectionMatrix, partialTick, camera, isFoggy, skyFogSetup);
		}
	}

	@Inject(method = "renderLevel", at = @At("RETURN"))
	private void nls$onImmersiveWorldFrameRendered(final CallbackInfo ci) {
		ImmersiveLoading.onWorldFrameRendered();
	}
}
