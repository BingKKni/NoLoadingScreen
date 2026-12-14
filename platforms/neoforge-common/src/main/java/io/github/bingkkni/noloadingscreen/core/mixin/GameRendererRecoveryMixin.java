package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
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

/** 渲染异常中止时配对收尾 GameRenderer 的雾效与特性管线。 */
@Mixin(GameRenderer.class)
public abstract class GameRendererRecoveryMixin implements FrameAbort {
	@Shadow @Final private GuiRenderer guiRenderer;
	@Shadow @Final private SubmitNodeStorage submitNodeStorage;
	@Shadow @Final private FeatureRenderDispatcher featureRenderDispatcher;
	@Shadow @Final private FogRenderer fogRenderer;
	@Unique private boolean nls$fogEnded;
	@Unique private boolean nls$featuresEnded;
	// 每帧渲染开始重置雾效与特性收尾标记
	@Inject(method = "render", at = @At("HEAD"))
	private void nls$beginRecoveryScope(final CallbackInfo ci) { nls$fogEnded = false; nls$featuresEnded = false; }
	// 记录 FogRenderer.endFrame 已执行
	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"))
	private void nls$trackFogEnd(final FogRenderer fog, final Operation<Void> original) {
		original.call(fog);
		nls$fogEnded = true;
	}
	// 记录 FeatureRenderDispatcher.endFrame 已执行
	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;endFrame()V"))
	private void nls$trackFeatureEnd(final FeatureRenderDispatcher features, final Operation<Void> original) {
		original.call(features);
		nls$featuresEnded = true;
	}
	// 异常中止时补全未结束的帧状态并清理节点队列
	@Override public void nls$abortFrame() {
		((FrameAbort) guiRenderer).nls$abortFrame();
		submitNodeStorage.clear();
		if (!nls$fogEnded) { fogRenderer.endFrame(); nls$fogEnded = true; }
		if (!nls$featuresEnded) { featureRenderDispatcher.endFrame(); nls$featuresEnded = true; }
	}
}
