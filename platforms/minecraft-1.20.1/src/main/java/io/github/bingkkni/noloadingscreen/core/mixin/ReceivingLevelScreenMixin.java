package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tracks vanilla ReceivingLevelScreen closure when joinServer acceleration is disabled. */
@Mixin(ReceivingLevelScreen.class)
public abstract class ReceivingLevelScreenMixin {
	@Inject(method = "onClose", at = @At("RETURN"))
	private void nls$onVanillaReceivingClosed(final CallbackInfo ci) {
		NoLoadingScreen.onVanillaReceivingScreenClosed();
	}
}
