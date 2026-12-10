package io.github.bingkkni.noloadingscreen.core.mixin;

import io.netty.channel.Channel;
import javax.annotation.Nullable;
import net.minecraft.network.INetHandler;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NetworkManager.class)
public interface NetworkManagerAccessor {
	@Accessor("channel")
	void nls$setChannel(@Nullable Channel channel);

	@Accessor("packetListener")
	void nls$setPacketListener(@Nullable INetHandler listener);
}
