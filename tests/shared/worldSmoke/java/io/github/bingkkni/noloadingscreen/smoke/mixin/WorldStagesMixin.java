package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.smoke.WorldLifecycleProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ImmersiveLoading.class, remap = false)
public abstract class WorldStagesMixin {
    @Inject(method = "completeSession", at = @At("RETURN"))
    private static void observecompleteSession(CallbackInfo ci) { WorldLifecycleProbe.completed(); }
    @Inject(method = "transitionTo", at = @At("RETURN"))
    private static void observeTransition(ImmersiveStage next, CallbackInfo ci) { WorldLifecycleProbe.transition(next); }
}
