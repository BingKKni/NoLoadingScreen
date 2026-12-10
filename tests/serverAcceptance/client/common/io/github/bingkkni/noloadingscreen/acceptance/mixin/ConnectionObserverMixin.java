package io.github.bingkkni.noloadingscreen.acceptance.mixin;

import io.github.bingkkni.noloadingscreen.acceptance.PacketObserver;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class ConnectionObserverMixin {
    @Inject(method = "channelActive", at = @At("HEAD"))
    private void observeBeforeHandshake(ChannelHandlerContext context, CallbackInfo ci) {
        PacketObserver.install(context.channel());
    }
}
