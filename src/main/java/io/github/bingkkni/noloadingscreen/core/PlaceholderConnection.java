package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.mixin.ConnectionAccessor;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.DefaultChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.ImmediateEventExecutor;
import java.nio.channels.ClosedChannelException;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.jspecify.annotations.Nullable;

/** Offline connection backing placeholder worlds so outgoing packets are dropped immediately. */
public final class PlaceholderConnection extends Connection {
	private static final ChannelFuture CLOSED = closedFuture();

	public PlaceholderConnection() {
		super(PacketFlow.CLIENTBOUND);
		if (ReplayCompatibility.isReplayModLoaded()) {
			((ConnectionAccessor) (Object) this).nls$setChannel(CLOSED.channel());
		}
	}

	private static ChannelFuture closedFuture() {
		EmbeddedChannel channel = new EmbeddedChannel();
		channel.close();
		return new DefaultChannelPromise(channel, ImmediateEventExecutor.INSTANCE)
			.setFailure(new ClosedChannelException());
	}

	/** Runs vanilla disconnect callbacks on a closed channel so loader networking hooks clean up naturally. */
	public void retire(final PacketListener listener) {
		ConnectionAccessor accessor = (ConnectionAccessor) (Object) this;
		accessor.nls$setChannel(CLOSED.channel());
		accessor.nls$setPacketListener(listener);
		try {
			this.handleDisconnection();
		} finally {
			accessor.nls$setPacketListener(null);
			accessor.nls$setChannel(ReplayCompatibility.isReplayModLoaded() ? CLOSED.channel() : null);
		}
	}

	@Override
	public void send(final Packet<?> packet, final @Nullable ChannelFutureListener listener, final boolean flush) {
		if (listener != null) CLOSED.addListener(listener);
	}

	@Override
	public void runOnceConnected(final Consumer<Connection> action) {}

	@Override
	public void flushChannel() {}
}
