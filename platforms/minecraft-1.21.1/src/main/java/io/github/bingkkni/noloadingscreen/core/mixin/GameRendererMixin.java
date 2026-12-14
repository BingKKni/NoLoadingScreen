package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 1.21.1 占位世界相机时间步准备与交接相机保留挂钩。 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	// 交接复用渲染引擎期间跳过相机重置
	@WrapOperation(
		method = "resetData",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;reset()V")
	)
	private void nls$keepOutgoingCamera(final Camera camera, final Operation<Void> original) {
		if (!NoLoadingScreen.shouldKeepEnginesForAdoption()) original.call(camera);
	}

	// 帧渲染前准备玩家与占位相机时间步
	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
	private DeltaTracker nls$preparePlaceholderCamera(final DeltaTracker time) {
		NoLoadingScreen.beforePlayerRender();
		return PlaceholderWorld.prepareRender(time);
	}
}
