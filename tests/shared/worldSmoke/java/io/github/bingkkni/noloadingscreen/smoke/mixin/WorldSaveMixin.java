package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.smoke.WorldLifecycleProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SavingWorldView.class, remap = false)
public abstract class WorldSaveMixin {
    @Inject(method = "capture", at = @At("RETURN"))
    private static void observecapture(CallbackInfo ci) { WorldLifecycleProbe.captured(); }
    @Inject(method = "install", at = @At("RETURN"))
    private static void observeinstall(CallbackInfo ci) { WorldLifecycleProbe.installed(); }
    @Inject(method = "finish", at = @At("RETURN"))
    private static void observefinish(CallbackInfo ci) { WorldLifecycleProbe.finished(); }
}
