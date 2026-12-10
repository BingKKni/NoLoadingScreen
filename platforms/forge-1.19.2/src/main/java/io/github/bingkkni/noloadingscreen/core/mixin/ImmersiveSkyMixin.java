package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Matrix4f;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gates cloud pass, sky pass, biome sky tint, and early character visibility for 7-stage immersive mode (1.18.2 - 1.19.2). */
@Mixin(LevelRenderer.class)
public abstract class ImmersiveSkyMixin {
	@WrapMethod(method = "renderClouds")
	private void nls$immersiveCloudsPass(
		final PoseStack poseStack,
		final Matrix4f projectionMatrix,
		final float partialTick,
		final double camX,
		final double camY,
		final double camZ,
		final Operation<Void> original
	) {
		if (ImmersiveLoading.allowsCloudsPass()) {
			original.call(
				poseStack,
				projectionMatrix,
				Float.valueOf(partialTick),
				Double.valueOf(camX),
				Double.valueOf(camY),
				Double.valueOf(camZ)
			);
		}
	}

	@WrapMethod(method = "renderSky")
	private void nls$immersiveSkyPass(
		final PoseStack poseStack,
		final Matrix4f projectionMatrix,
		final float partialTick,
		final Camera camera,
		final boolean isFoggy,
		final Runnable skyFogSetup,
		final Operation<Void> original
	) {
		if (ImmersiveLoading.allowsSkyPass()) {
			original.call(poseStack, projectionMatrix, Float.valueOf(partialTick), camera, Boolean.valueOf(isFoggy), skyFogSetup);
		}
	}

	@WrapOperation(
		method = "renderSky",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;getSkyColor(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"
		)
	)
	private Vec3 nls$maskStage3BiomeSkyColor(
		final ClientLevel level, final Vec3 cameraPos, final float partialTick, final Operation<Vec3> original
	) {
		return ImmersiveLoading.masksBiomeSkyColor() ? Vec3.ZERO : original.call(level, cameraPos, Float.valueOf(partialTick));
	}

	@WrapOperation(
		method = "renderSky",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;getSunriseColor(FF)[F"
		)
	)
	private float[] nls$maskStage3SunriseTint(
		final DimensionSpecialEffects effects,
		final float timeOfDay,
		final float partialTick,
		final Operation<float[]> original
	) {
		return ImmersiveLoading.masksBiomeSkyColor() ? null : original.call(effects, Float.valueOf(timeOfDay), Float.valueOf(partialTick));
	}

	@WrapOperation(
		method = "renderLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;isChunkCompiled(Lnet/minecraft/core/BlockPos;)Z"
		)
	)
	private boolean nls$renderLocalPlayerBeforeSpawnChunkCompiled(
		final LevelRenderer renderer, final BlockPos pos, final Operation<Boolean> original
	) {
		if (ImmersiveLoading.active()) {
			LocalPlayer player = Minecraft.getInstance().player;
			if (ImmersiveLoading.showsLocalPlayerWithoutTerrain(player) && pos.equals(player.blockPosition())) {
				return true;
			}
		}
		return original.call(renderer, pos).booleanValue();
	}

	@Inject(method = "renderLevel", at = @At("RETURN"))
	private void nls$onImmersiveWorldFrameRendered(final CallbackInfo ci) {
		ImmersiveLoading.onWorldFrameRendered();
	}
}
