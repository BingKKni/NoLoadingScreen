package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.NativeFeedbackSmoke;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = net.minecraft.client.renderer.ItemInHandRenderer.class)
public abstract class FeedbackHandsMixin {
    @Inject(method = {"renderHandsWithItems", "submitHandsWithItems"}, at = @At("HEAD"), require = 1)
    private void nls$observeFeedback(final CallbackInfo ci) {
        if (io.github.bingkkni.noloadingscreen.core.SavingWorldView.retainingScene()) NativeFeedbackSmoke.hands++;
    }
}
