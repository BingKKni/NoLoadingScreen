package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import java.util.List;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent.AdditionalSectionRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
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

    @WrapOperation(method = "compileSections", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;compileSync(Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Ljava/util/List;)V"))
    private void nls$compileLoadingTerrainAsync(SectionRenderDispatcher.RenderSection section,
        RenderSectionRegion region, List<AdditionalSectionRenderer> renderers, Operation<Void> original) {
        if (LoadingWork.active()) section.compileAsync(region, renderers);
        else original.call(section, region, renderers);
    }
}
