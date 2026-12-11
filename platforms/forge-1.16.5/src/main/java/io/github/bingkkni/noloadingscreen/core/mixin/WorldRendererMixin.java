package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserves promoted ClientWorlds across WorldRenderer.setLevel and routes loading chunks async (1.16.5). */
@Mixin(value = WorldRenderer.class, priority = 500)
public abstract class WorldRendererMixin {
	@Shadow
	@Nullable
	private ClientWorld level;

	@Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
	private void nls$preservePromotedLevel(@Nullable final ClientWorld newLevel, final CallbackInfo ci) {
		if (newLevel != null && newLevel == this.level && WorldPreload.isPromotingLevel(newLevel)) {
			ci.cancel();
		}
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
