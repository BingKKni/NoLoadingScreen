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

@Mixin(value = LevelRenderer.class, priority = 500)
public abstract class LevelRendererMixin {
	@Shadow
	private @Nullable ClientLevel level;

	@Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
	private void nls$preservePromotedLevel(final @Nullable ClientLevel newLevel, final CallbackInfo ci) {
		if (newLevel != null && newLevel == this.level && WorldPreload.isPromotingLevel(newLevel)) {
			ci.cancel();
		}
	}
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
