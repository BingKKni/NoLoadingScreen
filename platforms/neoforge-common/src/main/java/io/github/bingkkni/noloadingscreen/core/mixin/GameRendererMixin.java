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
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@WrapOperation(
		method = "resetData",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;reset()V")
	)
	private void nls$keepOutgoingCamera(final Camera camera, final Operation<Void> original) {
		// Preserve camera environment probe across adoption so the first frame never flashes black sky/fog.
		if (!NoLoadingScreen.shouldKeepEnginesForAdoption()) original.call(camera);
	}

	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
	private DeltaTracker nls$preparePlaceholderCamera(final DeltaTracker time) {
		NoLoadingScreen.beforePlayerRender();
		return PlaceholderWorld.prepareRender(time);
	}

	@Inject(
		method = "renderLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GameRenderer;extractCamera(F)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$refreshEnvironment(final DeltaTracker time, final CallbackInfo ci) {
		PlaceholderWorld.refreshEnvironment();
	}
}
