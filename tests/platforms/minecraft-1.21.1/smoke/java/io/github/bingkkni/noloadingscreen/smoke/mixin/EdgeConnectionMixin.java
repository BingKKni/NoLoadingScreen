package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.EdgeNetworkFixture;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class EdgeConnectionMixin {
    @Inject(method = "channelActive", at = @At("RETURN"), remap = false)
    private void edgeChannel(ChannelHandlerContext context, CallbackInfo ci) {
        EdgeNetworkFixture.install((Connection) (Object) this, context.channel());
    }
}
