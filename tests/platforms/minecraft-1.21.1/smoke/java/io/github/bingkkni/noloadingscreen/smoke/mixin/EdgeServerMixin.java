package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.EdgeNetworkFixture;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class EdgeServerMixin {
    @Inject(method = "tickServer", at = @At("HEAD"))
    private void edgeServer(CallbackInfo ci) { EdgeNetworkFixture.serverTick((MinecraftServer) (Object) this); }
}
