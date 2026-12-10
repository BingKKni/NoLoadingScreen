package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void nls$followViewBeforeLoaded(final CallbackInfo ci) {
		if (NoLoadingScreen.beforePlayerTick((LocalPlayer) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "aiStep", at = @At("HEAD"))
	private void nls$prepareHold(final CallbackInfo ci) {
		NoLoadingScreen.beforePlayerAiStep((LocalPlayer) (Object) this);
	}

	@Inject(method = "aiStep", at = @At("TAIL"))
	private void nls$holdPosition(final CallbackInfo ci) {
		NoLoadingScreen.onPlayerAiStep((LocalPlayer) (Object) this);
	}
}
