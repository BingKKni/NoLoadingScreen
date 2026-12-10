package io.github.bingkkni.noloadingscreen.verification.mixin;

import io.github.bingkkni.noloadingscreen.verification.SavingLifecycleVerification;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Explicit named/SRG selectors exercise the same wrapper in development and production. */
@Mixin(Minecraft.class)
public abstract class SavingFailureMixin {
	@Inject(method = {
		"clearLevel(Lnet/minecraft/client/gui/screen/Screen;)V",
		"func_213231_b(Lnet/minecraft/client/gui/screen/Screen;)V"
	}, at = @At("HEAD"), cancellable = true, remap = false)
	private void nls$failSavingAfterCapture(final Screen screen, final CallbackInfo ci) throws Exception {
		if (SavingLifecycleVerification.afterCapture((Minecraft) (Object) this)) ci.cancel();
	}
}
