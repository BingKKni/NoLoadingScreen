package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Shadow @Final private Minecraft minecraft;
	@Shadow private boolean renderHand;

	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void nls$recordSaveRender(final CallbackInfo ci) {
		ClientDiagnostics.count("worldFrames");
		if (ClientDiagnostics.first("render.flags")) {
			ClientDiagnostics.event("render.flags", "handEnabled=" + this.renderHand
				+ " hideGui=" + this.minecraft.options.hideGui
				+ " firstPerson=" + this.minecraft.options.getCameraType().isFirstPerson()
				+ " paused=" + this.minecraft.isPaused()
				+ " cameraIsPlayer=" + (this.minecraft.getCameraEntity() == this.minecraft.player)
				+ " mode=" + (this.minecraft.gameMode == null ? "none" : this.minecraft.gameMode.getPlayerMode())
				+ " invisible=" + (this.minecraft.player != null && this.minecraft.player.isInvisible())
				+ " emptyHand=" + (this.minecraft.player != null && this.minecraft.player.getMainHandItem().isEmpty()));
		}
	}
	@WrapOperation(
		method = "resetData",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;reset()V")
	)
	private void nls$keepOutgoingCamera(final Camera camera, final Operation<Void> original) {
		if (!NoLoadingScreen.shouldKeepEnginesForAdoption()) original.call(camera);
	}

	@ModifyVariable(method = "renderItemInHand", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float nls$interpolatePlaceholderHands(final float partialTick) {
		ClientDiagnostics.count("handPass");
		return PlaceholderWorld.localPartialTick(partialTick);
	}

	@ModifyVariable(method = {"bobView", "bobHurt"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float nls$interpolatePlaceholderCameraBob(final float partialTick) {
		return PlaceholderWorld.localPartialTick(partialTick);
	}

	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float nls$preparePlaceholderCamera(final float partialTick) {
		NoLoadingScreen.beforePlayerRender();
		return PlaceholderWorld.prepareRender(partialTick);
	}
}
