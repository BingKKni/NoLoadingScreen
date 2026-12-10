package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gates clear color, cloud preparation/render, sky pass, and biome sky tint for immersive stages (26.3). */
@Mixin(LevelRenderer.class)
public abstract class ImmersiveSkyMixin {
	@Unique private static final Vector4f NLS_BLACK_CLEAR = new Vector4f(0.0F, 0.0F, 0.0F, 1.0F);
	@Unique private static final Vector3fc NLS_BLACK_SKY = new Vector3f(0.0F, 0.0F, 0.0F);

	@Shadow @Final private LevelRenderState levelRenderState;

	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
	private Vector4f nls$immersiveClearColor(final Vector4f fogColor) {
		if (!ImmersiveLoading.allowsCloudsPass()) {
			this.levelRenderState.cloudColor = 0;
		}
		return ImmersiveLoading.forcesBlackClear() ? NLS_BLACK_CLEAR : fogColor;
	}

	@WrapMethod(method = "addSkyPass")
	private void nls$immersiveSkyPass(
		final FrameGraphBuilder graph, final CameraRenderState camera,
		final GpuBufferSlice fogBuffer, final Operation<Void> original
	) {
		if (!ImmersiveLoading.allowsSkyPass()) return;
		if (ImmersiveLoading.masksBiomeSkyColor()) {
			this.levelRenderState.skyRenderState.skyColor = NLS_BLACK_SKY;
		}
		original.call(graph, camera, fogBuffer);
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void nls$onImmersiveWorldFrameRendered(final CallbackInfo ci) {
		ImmersiveLoading.onWorldFrameRendered();
	}
}
