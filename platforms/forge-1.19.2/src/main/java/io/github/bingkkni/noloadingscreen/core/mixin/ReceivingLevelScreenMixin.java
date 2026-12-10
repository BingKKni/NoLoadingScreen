package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tracks vanilla ReceivingLevelScreen closure when joinServer acceleration is disabled (1.18.2 - 1.19.2). */
@Mixin(ReceivingLevelScreen.class)
public abstract class ReceivingLevelScreenMixin {
	@Inject(
		method = "tick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/ReceivingLevelScreen;onClose()V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$vanillaReady(final CallbackInfo ci) {
		NoLoadingScreen.onVanillaReceivingScreenClosed();
	}
}
