package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.1 晋升世界复用与加载期异步区段编译挂钩。 */
@Mixin(value = LevelRenderer.class, priority = 500)
public abstract class LevelRendererMixin {
	@Shadow
	private @Nullable ClientLevel level;

	// 晋升同一世界时跳过 setLevel，保留已编译区块网格
	@Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
	private void nls$preservePromotedLevel(final @Nullable ClientLevel newLevel, final CallbackInfo ci) {
		if (newLevel != null && newLevel == this.level && WorldPreload.isPromotingLevel(newLevel)) {
			ci.cancel();
		}
	}
	// 加载期将同步区段重建转为异步编译，避免阻塞渲染线程
	@WrapOperation(
		method = "compileSections",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;rebuildSectionSync(Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;Lnet/minecraft/client/renderer/chunk/RenderRegionCache;)V"
		)
	)
	private void nls$compileLoadingTerrainAsync(
		final SectionRenderDispatcher dispatcher,
		final SectionRenderDispatcher.RenderSection section,
		final RenderRegionCache cache,
		final Operation<Void> original
	) {
		if (LoadingWork.active()) section.rebuildSectionAsync(dispatcher, cache);
		else original.call(dispatcher, section, cache);
	}
}
