package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.mixin.NetworkManagerAccessor;
import io.netty.channel.ChannelFuture;
import io.netty.channel.DefaultChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.GenericFutureListener;
import io.netty.util.concurrent.ImmediateEventExecutor;
import java.nio.channels.ClosedChannelException;
import javax.annotation.Nullable;
import net.minecraft.network.INetHandler;
import net.minecraft.network.IPacket;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketDirection;

/** Offline connection backing placeholder worlds so outgoing packets are dropped immediately (1.16.5). */
public final class PlaceholderConnection extends NetworkManager {
	private static final ChannelFuture CLOSED = closedFuture();

	public PlaceholderConnection() {
		super(PacketDirection.CLIENTBOUND);
	}

	private static ChannelFuture closedFuture() {
		EmbeddedChannel channel = new EmbeddedChannel();
		channel.close();
		return new DefaultChannelPromise(channel, ImmediateEventExecutor.INSTANCE)
			.setFailure(new ClosedChannelException());
	}

	public void attach(final INetHandler listener) {
		NetworkManagerAccessor accessor = (NetworkManagerAccessor) (Object) this;
		accessor.nls$setChannel(ReplayCompatibility.isReplayModLoaded() ? CLOSED.channel() : null);
		accessor.nls$setPacketListener(listener);
	}

	@Override
	public void send(final IPacket<?> packet) {}

	@Override
	@SuppressWarnings({"unchecked", "rawtypes"})
	public void send(
		final IPacket<?> packet,
		@Nullable final GenericFutureListener<? extends Future<? super Void>> listener
	) {
		if (listener != null) {
			CLOSED.addListener((GenericFutureListener) listener);
		}
	}
}
