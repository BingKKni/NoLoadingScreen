package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.NativeFeedbackSmoke;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = io.github.bingkkni.noloadingscreen.core.SavingWorldView.class, remap = false)
public abstract class FeedbackSaveMixin {
    @Inject(method = "install", at = @At("RETURN"))
    private static void nls$observeFeedback(final CallbackInfo ci) {
        NativeFeedbackSmoke.installed(); NativeFeedbackSmoke.frame();
    }
}
