package io.github.bingkkni.noloadingscreen.core;

import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.DefaultChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.ImmediateEventExecutor;
import java.nio.channels.ClosedChannelException;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.jspecify.annotations.Nullable;

/** Offline connection backing placeholder worlds so outgoing packets are dropped immediately. */
final class PlaceholderConnection extends Connection {
	private static final ChannelFuture CLOSED = closedFuture();

	PlaceholderConnection() {
		super(PacketFlow.CLIENTBOUND);
	}

	private static ChannelFuture closedFuture() {
		EmbeddedChannel channel = new EmbeddedChannel();
		channel.close();
		return new DefaultChannelPromise(channel, ImmediateEventExecutor.INSTANCE)
			.setFailure(new ClosedChannelException());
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
