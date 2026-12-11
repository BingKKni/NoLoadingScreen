package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.smoke.NativeFeedbackSmoke;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FeedbackHandsMixin {
    @Inject(method = "submitHandsWithItems", at = @At("HEAD"))
    private void nls$observeFeedback(final CallbackInfo ci) {
        if (SavingWorldView.retainingScene()) NativeFeedbackSmoke.hands++;
    }
}
