package io.github.bingkkni.noloadingscreen.mpserver.mixin;

import io.github.bingkkni.noloadingscreen.mpserver.ConfigurationHold;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerConfigurationPacketListenerImpl.class)
public abstract class ConfigurationHoldMixin {
    // The build replaces this named selector from the supplied Tiny mappings.
    @Inject(method = "startConfiguration()V", at = @At("HEAD"), cancellable = true, remap = false)
    private void holdConfiguration(CallbackInfo ci) {
        if (ConfigurationHold.capture((ServerConfigurationPacketListenerImpl) (Object) this)) ci.cancel();
    }
}
