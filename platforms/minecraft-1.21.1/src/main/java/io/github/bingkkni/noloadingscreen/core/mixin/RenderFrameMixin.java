package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.MatrixStackSnapshot;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Scopes placeholder binding and OpenGL matrix/buffer rollback around GameRenderer#render in 1.21.1. */
@Mixin(Minecraft.class)
public abstract class RenderFrameMixin {
	@WrapOperation(
		method = "runTick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"
		)
	)
	private void nls$renderFrame(
		final GameRenderer renderer, final DeltaTracker time, final boolean drawWorld, final Operation<Void> original
	) {
		long timing = LoadingWork.startTiming();
		boolean bound = PlaceholderWorld.bind();
		MatrixStackSnapshot matrices = null;
		try {
			if (!bound) {
				original.call(renderer, time, drawWorld);
				return;
			}
			matrices = MatrixStackSnapshot.acquire(RenderSystem.getModelViewStack());
			Matrix4f textureMatrix = new Matrix4f(RenderSystem.getTextureMatrix());
			float[] shaderColor = RenderSystem.getShaderColor().clone();
			try {
				original.call(renderer, time, true);
			} catch (Throwable failure) {
				try {
					Minecraft client = (Minecraft) (Object) this;
					client.renderBuffers().bufferSource().endBatch();
					client.renderBuffers().crumblingBufferSource().endBatch();
					matrices.restore(RenderSystem.getModelViewStack());
					RenderSystem.applyModelViewMatrix();
					RenderSystem.setTextureMatrix(textureMatrix);
					RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
					PlaceholderWorld.onRenderFailed(failure);
				} catch (Throwable cleanup) {
					if (cleanup != failure) failure.addSuppressed(cleanup);
					throw failure;
				}
			}
		} finally {
			if (matrices != null) matrices.release();
			if (bound) PlaceholderWorld.unbind();
			LoadingWork.endTiming(LoadingWork.Stage.RENDER_FRAME, timing);
		}
	}
}
