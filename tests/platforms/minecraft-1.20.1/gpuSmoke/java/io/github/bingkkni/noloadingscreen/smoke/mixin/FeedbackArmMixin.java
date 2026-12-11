package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.smoke.NativeFeedbackSmoke;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class FeedbackArmMixin {
    @Inject(method = "renderPlayerArm", at = @At("HEAD"))
    private void nls$observeBareArm(final CallbackInfo ci) {
        if (SavingWorldView.retainingScene()) NativeFeedbackSmoke.arms++;
    }
}
