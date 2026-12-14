package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.mixin.ConnectionAccessor;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.jspecify.annotations.Nullable;

/** 1.21.1 占位世界离线连接，丢弃所有外发数据包。 */
public final class PlaceholderConnection extends Connection {
	private static final EmbeddedChannel CLOSED = closedChannel();

	public PlaceholderConnection() {
		super(PacketFlow.CLIENTBOUND);
		if (ReplayCompatibility.isReplayModLoaded()) {
			((ConnectionAccessor) (Object) this).nls$setChannel(CLOSED);
		}
	}

	private static EmbeddedChannel closedChannel() {
		EmbeddedChannel channel = new EmbeddedChannel();
		channel.close();
		return channel;
	}

	/** 在已关闭通道上触发原版断连回调，让加载器网络钩子自然清理。 */
	public void retire(final PacketListener listener) {
		ConnectionAccessor accessor = (ConnectionAccessor) (Object) this;
		accessor.nls$setChannel(CLOSED);
		accessor.nls$setPacketListener(listener);
		try {
			this.handleDisconnection();
		} finally {
			// 解绑监听器并按 ReplayMod 兼容状态恢复通道字段
			accessor.nls$setPacketListener(null);
			accessor.nls$setChannel(ReplayCompatibility.isReplayModLoaded() ? CLOSED : null);
		}
	}

	@Override
	public void send(final Packet<?> packet, final @Nullable PacketSendListener listener, final boolean flush) {
		if (listener != null) listener.onFailure();
	}

	@Override
	public void runOnceConnected(final Consumer<Connection> action) {}

	@Override
	public void flushChannel() {}
}
