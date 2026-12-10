package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@WrapOperation(
		method = "resetData",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;reset()V")
	)
	private void nls$keepOutgoingCamera(final Camera camera, final Operation<Void> original) {
		if (!NoLoadingScreen.shouldKeepEnginesForAdoption()) original.call(camera);
	}

	@ModifyVariable(method = "renderItemInHand", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float nls$interpolatePlaceholderHands(final float partialTick) {
		return PlaceholderWorld.localPartialTick(partialTick);
	}

	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float nls$preparePlaceholderCamera(final float partialTick) {
		NoLoadingScreen.beforePlayerRender();
		return PlaceholderWorld.prepareRender(partialTick);
	}
}
