package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.matrix.MatrixStack;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.util.math.vector.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gates cloud/sky passes for Immersive Mode, routes loading chunks async, and caps synthetic view distance. */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
	@Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
	private void nls$immersiveCloudsGate(
		final MatrixStack poseStack,
		final float partialTicks,
		final double camX,
		final double camY,
		final double camZ,
		final CallbackInfo ci
	) {
		if (!ImmersiveLoading.allowsCloudsPass()) {
			ci.cancel();
		}
	}

	@Inject(method = "renderSky", at = @At("HEAD"), cancellable = true)
	private void nls$immersiveSkyGate(final MatrixStack poseStack, final float partialTicks, final CallbackInfo ci) {
		if (!ImmersiveLoading.allowsSkyPass()) {
			ci.cancel();
		}
	}

	@Inject(method = "renderLevel", at = @At("RETURN"))
	private void nls$afterWorldFrameRendered(
		final MatrixStack poseStack,
		final float partialTicks,
		final long finishTimeNano,
		final boolean renderBlockOutline,
		final ActiveRenderInfo camera,
		final GameRenderer gameRenderer,
		final LightTexture lightmap,
		final Matrix4f projection,
		final CallbackInfo ci
	) {
		ImmersiveLoading.onWorldFrameRendered();
	}

	@Redirect(
		method = "compileChunksUntil",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/chunk/ChunkRenderDispatcher;rebuildChunkSync(Lnet/minecraft/client/renderer/chunk/ChunkRenderDispatcher$ChunkRender;)V"
		)
	)
	private void nls$compileLoadingTerrainAsync(
		final ChunkRenderDispatcher dispatcher,
		final ChunkRenderDispatcher.ChunkRender chunkRender
	) {
		if (LoadingWork.active()) {
			chunkRender.rebuildChunkAsync(dispatcher);
		} else {
			dispatcher.rebuildChunkSync(chunkRender);
		}
	}
}
