package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gates clear color, cloud mesh pass, sky pass, and biome sky tint for immersive stages (26.1.x). */
@Mixin(LevelRenderer.class)
public abstract class ImmersiveSkyMixin {
	@Unique private static final Vector4f NLS_BLACK_CLEAR = new Vector4f(0.0F, 0.0F, 0.0F, 1.0F);

	@Shadow @Final private LevelRenderState levelRenderState;

	@ModifyVariable(method = "renderLevel", at = @At("HEAD"), argsOnly = true)
	private Vector4f nls$immersiveClearColor(final Vector4f fogColor) {
		return ImmersiveLoading.forcesBlackClear() ? NLS_BLACK_CLEAR : fogColor;
	}

	@WrapMethod(method = "addCloudsPass")
	private void nls$immersiveCloudsPass(
		final FrameGraphBuilder graph, final CloudStatus status, final Vec3 cameraPos,
		final long ticks, final float partialTick, final int cloudColor, final float cloudHeight,
		final int cloudRange, final Operation<Void> original
	) {
		if (ImmersiveLoading.allowsCloudsPass()) {
			original.call(graph, status, cameraPos, ticks, partialTick, cloudColor, cloudHeight, cloudRange);
		}
	}

	@WrapMethod(method = "addSkyPass")
	private void nls$immersiveSkyPass(
		final FrameGraphBuilder graph, final CameraRenderState camera,
		final GpuBufferSlice fogBuffer, final Operation<Void> original
	) {
		if (!ImmersiveLoading.allowsSkyPass()) return;
		if (ImmersiveLoading.masksBiomeSkyColor()) {
			this.levelRenderState.skyRenderState.skyColor = 0;
		}
		original.call(graph, camera, fogBuffer);
	}

	@Inject(method = "renderLevel", at = @At("RETURN"))
	private void nls$onImmersiveWorldFrameRendered(final CallbackInfo ci) {
		ImmersiveLoading.onWorldFrameRendered();
	}
}
