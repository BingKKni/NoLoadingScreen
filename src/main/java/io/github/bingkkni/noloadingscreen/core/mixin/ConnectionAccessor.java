package io.github.bingkkni.noloadingscreen.core.mixin;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 写入 Connection 通道与包监听器以初始化离线占位连接。 */
@Mixin(Connection.class)
public interface ConnectionAccessor {
	@Accessor("channel")
	void nls$setChannel(@Nullable Channel channel);

	@Accessor("packetListener")
	void nls$setPacketListener(@Nullable PacketListener listener);
}
