package io.github.bingkkni.noloadingscreen.acceptance.mixin;

import io.github.bingkkni.noloadingscreen.acceptance.ProxyLifecycle;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class ViewObserverMixin {
    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void renderedOldWorld(CallbackInfo ci) { ProxyLifecycle.rendered(false); }
}
