package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorldPreload.class, remap = false)
public abstract class FeedbackSyncDelayMixin {
    @Unique private static boolean nls$delayed;

    @Inject(method = "applyServerSync", at = @At("RETURN"))
    private static void nls$delayClaimedSnapshot(final CallbackInfo ci) {
        if (!nls$delayed && WorldPreload.hasTarget()) {
            nls$delayed = true;
            try { Thread.sleep(1500L); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        }
    }
}
