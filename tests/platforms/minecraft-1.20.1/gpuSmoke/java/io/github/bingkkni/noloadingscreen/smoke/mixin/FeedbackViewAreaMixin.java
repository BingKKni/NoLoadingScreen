package io.github.bingkkni.noloadingscreen.smoke.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.smoke.NativeFeedbackSmoke;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(LevelRenderer.class)
public abstract class FeedbackViewAreaMixin {
    @WrapMethod(method = "allChanged")
    private void nls$observeFullReload(final Operation<Void> original) {
        if (WorldPreload.isPromotedSession()) NativeFeedbackSmoke.reloads++;
        original.call();
    }
}
