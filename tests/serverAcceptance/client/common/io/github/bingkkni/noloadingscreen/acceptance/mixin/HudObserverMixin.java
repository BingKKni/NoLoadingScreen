package io.github.bingkkni.noloadingscreen.acceptance.mixin;

import io.github.bingkkni.noloadingscreen.acceptance.ProxyLifecycle;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class HudObserverMixin {
    @Inject(method = "render", at = @At("RETURN"))
    private void renderedHud(CallbackInfo ci) { ProxyLifecycle.rendered(true); }
}
