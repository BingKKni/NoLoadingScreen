package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Releases chunk readiness early only when singleplayer or a transfer chunk is eligible. */
@Mixin(targets = "net.minecraft.client.multiplayer.LevelLoadTracker$WaitingForPlayerChunk")
public abstract class WaitingForPlayerChunkMixin {
	@Inject(method = "isReady", at = @At("HEAD"), cancellable = true)
	private void nls$releaseChunkReadiness(final CallbackInfoReturnable<Boolean> cir) {
		if (ImmersiveLoading.active()) {
			cir.setReturnValue(false);
			return;
		}
		if (NoLoadingScreen.canReleaseTerrain()) {
			NoLoadingScreen.onGateReleased();
			cir.setReturnValue(true);
		}
	}
}
