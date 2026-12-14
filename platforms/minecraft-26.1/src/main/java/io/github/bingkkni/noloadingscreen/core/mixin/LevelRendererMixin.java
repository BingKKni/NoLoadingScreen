package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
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

/** 26.1 区块渲染控制：保留晋升世界、编译前刷光照、禁淡入并异步化编译。 */
@Mixin(value = LevelRenderer.class, priority = 500)
public abstract class LevelRendererMixin {
	@Shadow private @Nullable ClientLevel level;

	// 晋升为同一 ClientLevel 实例时跳过重复 setLevel 重建
	@Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
	private void nls$preservePromotedLevel(final @Nullable ClientLevel incoming, final CallbackInfo ci) {
		if (incoming != null && this.level == incoming && WorldPreload.isPromotingLevel(incoming)) {
			ci.cancel();
		}
	}

	// 构建区块渲染区域前先冲刷待处理光照队列
	@Inject(method = "compileSections", at = @At("HEAD"))
	private void nls$commitLightBeforeRegions(final CallbackInfo ci) {
		WorldPreloadPlatform.flushLightBeforeRegions(this.level);
	}

	// 预加载、加载期与晋升会话下关闭区块淡入时长
	@WrapOperation(
		method = "compileSections",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;setFadeDuration(J)V"
		)
	)
	private void nls$instantPreloadVisibility(
		final SectionRenderDispatcher.RenderSection section, final long fadeDuration, final Operation<Void> original
	) {
		original.call(
			section,
			(PlaceholderWorld.hasPreloadedTerrain() || LoadingWork.active() || WorldPreload.isPromotedSession())
				? 0L
				: fadeDuration
		);
	}

	// 加载期将同步区块重建改为异步，避免主线程卡顿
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
		if (LoadingWork.active()) section.rebuildSectionAsync(cache);
		else original.call(dispatcher, section, cache);
	}
}
