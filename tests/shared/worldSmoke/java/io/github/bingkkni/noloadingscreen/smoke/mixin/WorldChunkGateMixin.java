package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveChunkQueue;
import io.github.bingkkni.noloadingscreen.smoke.WorldLifecycleProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ImmersiveChunkQueue.class, remap = false)
public abstract class WorldChunkGateMixin {
    @Inject(method = "farTerrainReady", at = @At("RETURN"))
    private void observeGate(CallbackInfoReturnable<Boolean> result) {
        WorldLifecycleProbe.farGate(result.getReturnValue());
    }
}
