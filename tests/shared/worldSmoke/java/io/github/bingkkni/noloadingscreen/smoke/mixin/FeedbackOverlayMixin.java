package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.NativeFeedbackSmoke;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = io.github.bingkkni.noloadingscreen.core.gui.LoadingHud.class, remap = false)
public abstract class FeedbackOverlayMixin {
    @Inject(method = "draw", at = @At("HEAD"))
    private static void nls$observeFeedback(final CallbackInfo ci) {
        if (io.github.bingkkni.noloadingscreen.core.NoLoadingScreen.shouldDrawOverlay()) NativeFeedbackSmoke.overlays++;
    }
}
