package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import io.github.bingkkni.noloadingscreen.core.platform.FrameAbort;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 追踪单帧渲染子系统结束状态，帧中断时安全回滚并释放资源。 */
@Mixin(GameRenderer.class)
public abstract class GameRendererRecoveryMixin implements FrameAbort {
	@Shadow @Final private GuiRenderer guiRenderer;
	@Shadow @Final private SubmitNodeStorage submitNodeStorage;
	@Shadow @Final private FeatureRenderDispatcher featureRenderDispatcher;
	@Shadow @Final private FogRenderer fogRenderer;
	@Shadow @Final private CrossFrameResourcePool resourcePool;
	@Shadow private boolean useUiLightmap;
	@Unique private boolean nls$fogEnded = true;
	@Unique private boolean nls$featuresEnded = true;
	@Unique private boolean nls$poolEnded = true;

	// 提取阶段可能先于 render 失败，从帧入口重置各子系统结束标记
	@Inject(method = "update", at = @At("HEAD"))
	private void nls$beginRecoveryScope(final CallbackInfo ci) {
		nls$fogEnded = false;
		nls$featuresEnded = false;
		nls$poolEnded = false;
	}

	// 记录 FogRenderer 已正常收尾
	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"))
	private void nls$trackFogEnd(final FogRenderer fog, final Operation<Void> original) {
		original.call(fog);
		nls$fogEnded = true;
	}

	// 记录 FeatureRenderDispatcher 已正常收尾
	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;endFrame()V"))
	private void nls$trackFeatureEnd(final FeatureRenderDispatcher features, final Operation<Void> original) {
		original.call(features);
		nls$featuresEnded = true;
	}

	// 记录 CrossFrameResourcePool 已正常收尾
	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/resource/CrossFrameResourcePool;endFrame()V"))
	private void nls$trackPoolEnd(final CrossFrameResourcePool pool, final Operation<Void> original) {
		original.call(pool);
		nls$poolEnded = true;
	}

	// 补齐未结束的帧收尾调用，恢复光照与提交队列
	@Override public void nls$abortFrame() {
		useUiLightmap = false;
		((FrameAbort) guiRenderer).nls$abortFrame();
		submitNodeStorage.clear();
		if (!nls$fogEnded) { fogRenderer.endFrame(); nls$fogEnded = true; }
		if (!nls$featuresEnded) { featureRenderDispatcher.endFrame(); nls$featuresEnded = true; }
		if (!nls$poolEnded) { resourcePool.endFrame(); nls$poolEnded = true; }
	}
}
