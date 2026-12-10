package io.github.bingkkni.noloadingscreen.acceptance;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.netty.channel.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

/** Observes every outbound object before encoding; never cancels or rewrites a packet. */
public final class PacketObserver extends ChannelOutboundHandlerAdapter {
    public static final AtomicInteger channels = new AtomicInteger();
    public static final AtomicInteger closedChannels = new AtomicInteger();
    public static final AtomicInteger movement = new AtomicInteger();
    public static final AtomicInteger acknowledgements = new AtomicInteger();
    public static final AtomicInteger earlyMovement = new AtomicInteger();
    public static volatile String failure;
    private static final Object LOCK = new Object();
    private final int id = channels.incrementAndGet();
    public static void install(Channel channel) {
        if (channel.pipeline().get("nls_acceptance") == null) {
            PacketObserver observer = new PacketObserver();
            channel.pipeline().addLast("nls_acceptance", observer);
            observer.channelEvent(channel, "ACTIVE");
            channel.closeFuture().addListener(future -> {
                closedChannels.incrementAndGet();
                observer.channelEvent(channel, "CLOSED");
            });
        }
    }
    private void channelEvent(Channel channel, String event) {
        synchronized (LOCK) {
            try {
                Files.writeString(Path.of("channels.tsv"), System.nanoTime() + "\t" + id + "\t" + event + "\t"
                    + Lifecycle.stage + "\t" + channel.localAddress() + "\t" + channel.remoteAddress() + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Exception e) { failure = e.toString(); }
        }
    }
    @Override public void write(ChannelHandlerContext ctx, Object packet, ChannelPromise promise) throws Exception {
        boolean moving = packet instanceof ServerboundMovePlayerPacket;
        boolean ack = packet instanceof ServerboundAcceptTeleportationPacket;
        boolean loading = PlaceholderWorld.active();
        if (moving) { movement.incrementAndGet(); if (loading) earlyMovement.incrementAndGet(); }
        if (ack) acknowledgements.incrementAndGet();
        synchronized (LOCK) {
            try {
                Files.writeString(Path.of("packets.tsv"), System.nanoTime() + "\t" + id + "\t" + Lifecycle.stage
                    + "\t" + packet.getClass().getSimpleName() + "\t" + loading + "\t" + NoLoadingScreen.scenario() + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Exception e) { failure = e.toString(); }
        }
        super.write(ctx, packet, promise);
    }
}
