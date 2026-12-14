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

/** 驱动占位场景光照图、相机时间步进与环境属性刷新。 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin implements LightmapTarget {
	@Shadow @Final private LightmapRenderStateExtractor lightmapRenderStateExtractor;

	@Override
	public void nls$tickLightmap() {
		if (this.lightmapRenderStateExtractor != null) {
			this.lightmapRenderStateExtractor.tick();
		}
	}
	// 渲染更新前准备玩家与占位相机时间步
	@ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true)
	private DeltaTracker nls$preparePlaceholderCamera(final DeltaTracker deltaTracker) {
		NoLoadingScreen.beforePlayerRender();
		return PlaceholderWorld.prepareRender(deltaTracker);
	}

	// 渲染更新后刷新占位与晋升世界的环境探针
	@Inject(method = "update", at = @At("RETURN"))
	private void nls$refreshEnvironment(final DeltaTracker deltaTracker, final CallbackInfo ci) {
		PlaceholderWorld.refreshEnvironment();
		WorldPreload.refreshPromotedEnvironment(Minecraft.getInstance());
	}

	// 提取与渲染阶段冻结占位世界的时间插值
	@ModifyVariable(method = {"extract", "render"}, at = @At("HEAD"), argsOnly = true)
	private DeltaTracker nls$freezePlaceholderScene(final DeltaTracker deltaTracker) {
		return PlaceholderWorld.renderDelta(deltaTracker);
	}
}
