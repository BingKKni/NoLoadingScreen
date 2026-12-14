package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 晋升预载世界时保留已建网格，并将加载期同步区块编译转为异步。 */
@Mixin(value = LevelRenderer.class, priority = 500)
public abstract class LevelRendererMixin {
	@Shadow
	private @Nullable ClientLevel level;

	// 原地晋升同一 ClientLevel 时跳过 setLevel 重建
	@Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
	private void nls$preservePromotedLevel(final @Nullable ClientLevel newLevel, final CallbackInfo ci) {
		if (newLevel != null && newLevel == this.level && WorldPreload.isPromotingLevel(newLevel)) {
			ci.cancel();
		}
	}
	// 加载工作期内将同步区块重建改为异步编译以防掉帧
	@WrapOperation(
		method = "compileChunks",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/chunk/ChunkRenderDispatcher;rebuildChunkSync(Lnet/minecraft/client/renderer/chunk/ChunkRenderDispatcher$RenderChunk;Lnet/minecraft/client/renderer/chunk/RenderRegionCache;)V"
		)
	)
	private void nls$compileLoadingTerrainAsync(
		final ChunkRenderDispatcher dispatcher,
		final ChunkRenderDispatcher.RenderChunk chunk,
		final RenderRegionCache cache,
		final Operation<Void> original
	) {
		if (LoadingWork.active()) chunk.rebuildChunkAsync(dispatcher, cache);
		else original.call(dispatcher, chunk, cache);
	}
}
