package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.FrameAbort;
import io.github.bingkkni.noloadingscreen.core.platform.MatrixStackSnapshot;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.github.bingkkni.noloadingscreen.core.platform.TextureState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only renderer work is bound/caught. Tasks, packets, ticks and NeoForge frame events stay vanilla. */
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
		Minecraft client = (Minecraft) (Object) this;
		long timing = LoadingWork.startTiming();
		boolean bound = PlaceholderWorld.bind();
		MatrixStackSnapshot matrices = null;
		try {
			if (!bound) {
				original.call(renderer, time, drawWorld);
				return;
			}
			matrices = MatrixStackSnapshot.acquire(RenderSystem.getModelViewStack());
			var projection = RenderSystem.getProjectionMatrixBuffer();
			var projectionType = RenderSystem.getProjectionType();
			var fog = RenderSystem.getShaderFog();
			Runnable texture = TextureState.rollback();
			var color = RenderSystem.outputColorTextureOverride;
			var depth = RenderSystem.outputDepthTextureOverride;
			try {
				original.call(renderer, time, true);
				if (NoLoadingScreen.needsCreationFallback() && !client.noRender && client.isGameLoadFinished()
					&& SceneRenderer.countRenderedSections(client) > 0) {
					NoLoadingScreen.onCreationFrameRendered(client);
				}
			} catch (Throwable failure) {
				try {
					((FrameAbort) renderer).nls$abortFrame();
					client.renderBuffers().bufferSource().endBatch();
					client.renderBuffers().crumblingBufferSource().endBatch();
					matrices.restore(RenderSystem.getModelViewStack());
					RenderSystem.setProjectionMatrix(projection, projectionType);
					RenderSystem.setShaderFog(fog);
					texture.run();
					RenderSystem.outputColorTextureOverride = color;
					RenderSystem.outputDepthTextureOverride = depth;
					PlaceholderWorld.onRenderFailed(failure);
					if (NoLoadingScreen.needsCreationFallback()) original.call(renderer, time, false);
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
