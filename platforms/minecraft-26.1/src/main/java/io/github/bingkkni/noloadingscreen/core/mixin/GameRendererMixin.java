package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.LightmapTarget;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.1 GameRenderer 钩子：驱动光照图更新与占位相机/渲染插值切换。 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin implements LightmapTarget {
	@Shadow @Final private LightmapRenderStateExtractor lightmapRenderStateExtractor;

	// 推进光照图提取器状态
	@Override
	public void nls$tickLightmap() {
		if (this.lightmapRenderStateExtractor != null) {
			this.lightmapRenderStateExtractor.tick();
		}
	}

	// 更新相机前准备占位渲染并替换 DeltaTracker
	@ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true)
	private DeltaTracker nls$preparePlaceholderCamera(final DeltaTracker deltaTracker) {
		NoLoadingScreen.beforePlayerRender();
		return PlaceholderWorld.prepareRender(deltaTracker);
	}

	// 相机更新后刷新占位与晋升世界环境效果
	@Inject(method = "update", at = @At("RETURN"))
	private void nls$refreshEnvironment(
		final DeltaTracker deltaTracker, final boolean advanceGameTime, final CallbackInfo ci
	) {
		PlaceholderWorld.refreshEnvironment();
		WorldPreload.refreshPromotedEnvironment(Minecraft.getInstance());
	}

	// 提取与渲染阶段对占位场景应用冻结/平滑后的 DeltaTracker
	@ModifyVariable(method = {"extract", "render"}, at = @At("HEAD"), argsOnly = true)
	private DeltaTracker nls$freezePlaceholderScene(final DeltaTracker deltaTracker) {
		return PlaceholderWorld.renderDelta(deltaTracker);
	}
}
