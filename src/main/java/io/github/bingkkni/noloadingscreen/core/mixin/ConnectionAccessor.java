package io.github.bingkkni.noloadingscreen.core.mixin;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Connection.class)
public interface ConnectionAccessor {
	@Accessor("channel")
	void nls$setChannel(@Nullable Channel channel);

	@Accessor("packetListener")
	void nls$setPacketListener(@Nullable PacketListener listener);
}
