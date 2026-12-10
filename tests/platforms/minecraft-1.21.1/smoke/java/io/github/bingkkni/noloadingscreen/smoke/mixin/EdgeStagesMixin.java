package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.smoke.EdgeWorldAcceptance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Read-only observers; no production cancellation, return value or field replacement. */
@Mixin(value = ImmersiveLoading.class, remap = false)
public abstract class EdgeStagesMixin {
    @Inject(method = "transitionTo", at = @At("RETURN"))
    private static void edgeStage(ImmersiveStage next, CallbackInfo ci) { EdgeWorldAcceptance.transition(next); }
    @Inject(method = "completeSession", at = @At("RETURN"))
    private static void edgeComplete(CallbackInfo ci) { EdgeWorldAcceptance.completed(); }
    @Inject(method = "admitChunk", at = @At("RETURN"))
    private static void edgeAdmission(CallbackInfo ci) { EdgeWorldAcceptance.admitted(); }
    @Inject(method = "onPlayerPosition", at = @At("RETURN"))
    private static void edgePosition(CallbackInfo ci) { EdgeWorldAcceptance.positioned(); }
}
