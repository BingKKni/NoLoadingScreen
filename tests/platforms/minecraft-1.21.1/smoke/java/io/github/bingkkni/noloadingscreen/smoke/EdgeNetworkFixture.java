package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.platform.ImmersivePlatform;
import io.netty.channel.*;
import io.netty.util.ReferenceCountUtil;
import java.nio.channels.ClosedChannelException;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;

/** Test-owned transport queue for real integrated-server packets; no renderer scheduler changes. */
public final class EdgeNetworkFixture extends ChannelDuplexHandler {
    private record Pending(Object packet, ChannelPromise promise) {}
    private static final List<EdgeNetworkFixture> CHANNELS = new CopyOnWriteArrayList<>();
    public static final AtomicInteger held = new AtomicInteger(), released = new AtomicInteger();
    public static final AtomicInteger earlyMovement = new AtomicInteger(), movement = new AtomicInteger();
    public static final AtomicInteger teleports = new AtomicInteger(), channelsOpened = new AtomicInteger(), channelsClosed = new AtomicInteger();
    private static volatile boolean hold;
    private static MinecraftServer configuredServer;
    private static final Set<UUID> configuredPlayers = new HashSet<>();
    private final boolean serverSide;
    private final Deque<Pending> pending = new ArrayDeque<>();
    private ChannelHandlerContext context;

    private EdgeNetworkFixture(boolean serverSide) { this.serverSide = serverSide; }

    public static void install(Connection connection, Channel channel) {
        if (!Boolean.getBoolean("nls.verify.edge")) return;
        EdgeNetworkFixture fixture = new EdgeNetworkFixture(connection.getReceiving() == PacketFlow.SERVERBOUND);
        channel.pipeline().addBefore("packet_handler", "nls_edge_transport", fixture);
        CHANNELS.add(fixture);
        channelsOpened.incrementAndGet();
    }

    public static void arm(boolean delay) {
        hold = delay;
        held.set(0); released.set(0); earlyMovement.set(0); movement.set(0); teleports.set(0);
    }

    public static void release() {
        hold = false;
        for (EdgeNetworkFixture fixture : CHANNELS) {
            ChannelHandlerContext ctx = fixture.context;
            if (ctx != null) ctx.executor().execute(fixture::drain);
        }
    }

    public static int pendingCount() { return held.get() - released.get(); }

    @Override public void handlerAdded(ChannelHandlerContext ctx) { context = ctx; }

    @Override public void write(ChannelHandlerContext ctx, Object packet, ChannelPromise promise) throws Exception {
        if (!serverSide && packet instanceof Packet<?> gamePacket && ImmersivePlatform.isBlockedOutgoingPacket(gamePacket)) {
            movement.incrementAndGet();
            if (ImmersiveLoading.active()) earlyMovement.incrementAndGet();
        }
        if (serverSide && packet instanceof ClientboundPlayerPositionPacket) teleports.incrementAndGet();
        if (serverSide && hold && (packet instanceof ClientboundLevelChunkWithLightPacket
            || packet instanceof ClientboundLightUpdatePacket || packet instanceof ClientboundChunkBatchStartPacket
            || packet instanceof ClientboundChunkBatchFinishedPacket)) {
            pending.addLast(new Pending(packet, promise));
            held.incrementAndGet();
            return;
        }
        super.write(ctx, packet, promise);
    }

    private void drain() {
        while (!pending.isEmpty()) {
            Pending entry = pending.removeFirst();
            context.write(entry.packet(), entry.promise());
            released.incrementAndGet();
        }
        context.flush();
    }

    @Override public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        while (!pending.isEmpty()) {
            Pending entry = pending.removeFirst();
            ReferenceCountUtil.release(entry.packet());
            entry.promise().tryFailure(new ClosedChannelException());
            released.incrementAndGet();
        }
        CHANNELS.remove(this);
        channelsClosed.incrementAndGet();
        super.channelInactive(ctx);
    }

    public static void serverTick(MinecraftServer server) {
        if (!Boolean.getBoolean("nls.verify.edge")) return;
        if (configuredServer != server) {
            configuredServer = server;
            configuredPlayers.clear();
            server.overworld().setDefaultSpawnPos(new BlockPos(8, 80, 8), 0);
            server.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0, server);
            server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            server.overworld().setBlockAndUpdate(EdgeWorldAcceptance.MARKER,
                EdgeWorldAcceptance.scenario.equals("spawn-shift") ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!configuredPlayers.add(player.getUUID())) continue;
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(server.overworld(), 8.5, 80.0, 8.5, 0, 0);
        }
    }
}
