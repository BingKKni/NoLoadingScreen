package io.github.bingkkni.noloadingscreen.acceptance.mixin;

import io.github.bingkkni.noloadingscreen.acceptance.Lifecycle;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class FrameMixin {
    @Unique private int acceptanceFrameDepth;

    @Inject(method = "runTick", at = @At("HEAD"))
    private void enterFrame(boolean advanceTime, CallbackInfo ci) { acceptanceFrameDepth++; }

    @Inject(method = "runTick", at = @At("RETURN"))
    private void observeFrame(boolean advanceTime, CallbackInfo ci) {
        // Forced drawing inside disconnect is not a completed client lifecycle boundary.
        if (--acceptanceFrameDepth != 0) return;
        try { Lifecycle.frame((Minecraft) (Object) this); }
        catch (Throwable failure) { failure.printStackTrace(); Runtime.getRuntime().halt(1); }
    }
}
