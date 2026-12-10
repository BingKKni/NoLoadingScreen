package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.WorldPacketTrace;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class WorldConnectionTraceMixin {
    @Inject(method = "channelActive", at = @At("HEAD"))
    private void observeChannel(ChannelHandlerContext context, CallbackInfo ci) {
        WorldPacketTrace.install(context.channel());
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"))
    private void observeOrigin(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        WorldPacketTrace.sending(packet);
    }
}
