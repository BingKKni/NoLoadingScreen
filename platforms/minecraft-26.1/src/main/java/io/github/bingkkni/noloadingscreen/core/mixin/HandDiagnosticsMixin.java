package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observes native rendering without changing hand visibility or third-party decisions. */
@Mixin(ItemInHandRenderer.class)
public abstract class HandDiagnosticsMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"))
    private void nls$recordHands(final CallbackInfo ci) {
        ClientDiagnostics.count("hands");
    }

    @Inject(method = "renderHandsWithItems", at = @At("RETURN"))
    private void nls$recordHandsReturn(final CallbackInfo ci) {
        ClientDiagnostics.count("handsReturned");
    }

    @Inject(method = "renderPlayerArm", at = @At("RETURN"))
    private void nls$recordArmReturn(final CallbackInfo ci) {
        ClientDiagnostics.count("armsReturned");
    }

    @Inject(method = "renderPlayerArm", at = @At("HEAD"))
    private void nls$recordArm(final CallbackInfo ci) {
        ClientDiagnostics.count("arms");
    }
}
