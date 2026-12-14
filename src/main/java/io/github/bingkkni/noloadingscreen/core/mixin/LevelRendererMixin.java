package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 加载与预加载阶段禁用区块淡入延迟并异步编译区块网格。 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	// 预加载、加载或晋升阶段关闭区块渐显时间
	@ModifyExpressionValue(
		method = "*",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/renderer/state/OptionsRenderState;chunkSectionFadeInTime:D",
			opcode = Opcodes.GETFIELD
		),
		require = 1
	)
	private double nls$instantPreloadVisibility(final double fadeInTime) {
		return (PlaceholderWorld.hasPreloadedTerrain() || LoadingWork.active() || WorldPreload.isPromotedSession())
			? 0.0
			: fadeInTime;
	}

	// 加载期将同步区块编译改为异步，避免卡顿渲染线程
	@WrapOperation(method = "compileSections", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;compileSync(Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;)V"))
	private void nls$compileLoadingTerrainAsync(final SectionRenderDispatcher.RenderSection section,
		final RenderSectionRegion region, final Operation<Void> original) {
		if (LoadingWork.active()) section.compileAsync(region);
		else original.call(section, region);
	}
}
