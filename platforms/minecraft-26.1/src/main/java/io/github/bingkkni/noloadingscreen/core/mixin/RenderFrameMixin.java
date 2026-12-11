package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.TracyFrameCapture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.TimerQuery;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.platform.FrameAbort;
import io.github.bingkkni.noloadingscreen.core.platform.MatrixStackSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.Gizmos;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** The 26.1 frame includes camera update and extraction, but no live ticks or packet drain. */
@Mixin(Minecraft.class)
public abstract class RenderFrameMixin {
	@Unique private boolean nls$presentationStarted;

	@ModifyExpressionValue(
		method = "renderFrame",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/renderer/state/GameRenderState;framerateLimit:I",
			opcode = Opcodes.GETFIELD
		)
	)
	private int nls$recordFrameLimit(final int limit) {
		LoadingWork.frameLimit(limit);
		return limit;
	}

	@WrapOperation(
		method = "renderFrame",
		at = @At(
			value = "INVOKE",
			target = "Lcom/mojang/blaze3d/systems/RenderSystem;flipFrame(Lcom/mojang/blaze3d/TracyFrameCapture;)V"
		)
	)
	private void nls$presentFrame(final TracyFrameCapture capture, final Operation<Void> original) {
		this.nls$presentationStarted = true;
		original.call(capture);
	}

	@WrapMethod(method = "renderFrame")
	private void nls$renderFrame(final boolean advanceGameTime, final Operation<Void> original) {
		long timing = LoadingWork.startTiming();
		boolean bound = PlaceholderWorld.bind();
		boolean previousPresentation = this.nls$presentationStarted;
		this.nls$presentationStarted = false;
		MatrixStackSnapshot matrices = null;
		try {
			if (!bound) {
				original.call(advanceGameTime);
				return;
			}
			Minecraft client = (Minecraft) (Object) this;
			ClientDiagnostics.count("worldFrames");
			if (ClientDiagnostics.first("render.flags")) {
				ClientDiagnostics.event("render.flags", "hideGui=" + client.options.hideGui
					+ " firstPerson=" + client.options.getCameraType().isFirstPerson()
					+ " paused=" + client.isPaused()
					+ " cameraIsPlayer=" + (client.getCameraEntity() == client.player)
					+ " mode=" + (client.gameMode == null ? "none" : client.gameMode.getPlayerMode()));
			}
			matrices = MatrixStackSnapshot.acquire(RenderSystem.getModelViewStack());
			var projection = RenderSystem.getProjectionMatrixBuffer();
			var projectionType = RenderSystem.getProjectionType();
			var fog = RenderSystem.getShaderFog();
			var color = RenderSystem.outputColorTextureOverride;
			var depth = RenderSystem.outputDepthTextureOverride;
			boolean queryWasRecording = TimerQuery.getInstance().isRecording();
			try (Gizmos.TemporaryCollection ignored = client.levelRenderer != null
					? client.levelRenderer.collectPerFrameGizmos() : null) {
				original.call(advanceGameTime || SavingWorldView.retainingScene());
			} catch (Throwable failure) {
				if (this.nls$presentationStarted) throw failure;
				try {
					((FrameAbort) client.gameRenderer).nls$abortFrame();
					client.renderBuffers().bufferSource().endBatch();
					client.renderBuffers().crumblingBufferSource().endBatch();
					matrices.restore(RenderSystem.getModelViewStack());
					RenderSystem.setProjectionMatrix(projection, projectionType);
					RenderSystem.setShaderFog(fog);
					RenderSystem.outputColorTextureOverride = color;
					RenderSystem.outputDepthTextureOverride = depth;
					if (!queryWasRecording && TimerQuery.getInstance().isRecording()) {
						TimerQuery.getInstance().endProfile().cancel();
					}
					RenderSystem.flipFrame(null);
					PlaceholderWorld.onRenderFailed(failure);
				} catch (Throwable cleanup) {
					if (cleanup != failure) failure.addSuppressed(cleanup);
					throw failure;
				}
			}
		} finally {
			if (matrices != null) matrices.release();
			this.nls$presentationStarted = previousPresentation;
			if (bound) PlaceholderWorld.unbind();
			LoadingWork.endTiming(LoadingWork.Stage.RENDER_FRAME, timing);
		}
	}
}
