package mesh.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import mesh.Markers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lifecycle markers only; mesh counters live exclusively in the native observer. */
@Mixin(value = ImmersiveLoading.class, remap = false)
public abstract class StageMixin {
    @Inject(method = "transitionTo", at = @At("RETURN"))
    private static void mesh$stage(ImmersiveStage next, CallbackInfo ci) {
        Markers.mark("stage-" + next.order());
    }

    @Inject(method = "completeSession", at = @At("RETURN"))
    private static void mesh$stagingComplete(CallbackInfo ci) {
        Markers.mark("staging-complete");
    }
}
