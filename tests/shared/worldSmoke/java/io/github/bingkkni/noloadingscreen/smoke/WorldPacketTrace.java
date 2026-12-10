package io.github.bingkkni.noloadingscreen.smoke;

import com.google.gson.Gson;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.netty.channel.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

/** Optional read-only wire diagnostics, installed before the first connection handshake. */
public final class WorldPacketTrace extends ChannelOutboundHandlerAdapter {
    public static final boolean ENABLED = Boolean.getBoolean("nls.verify.worldPackets");
    private static final Gson JSON = new Gson();
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final Map<Packet<?>, Map<String, Object>> ORIGINS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Object FILE_LOCK = new Object();
    private long cycle;
    private int positions;

    public static void install(Channel channel) {
        if (ENABLED && channel.pipeline().get("nls_world_packet_trace") == null)
            channel.pipeline().addLast("nls_world_packet_trace", new WorldPacketTrace());
    }

    public static void sending(Packet<?> packet) {
        if (!ENABLED || !(packet instanceof ServerboundMovePlayerPacket)) return;
        Map<String, Object> snapshot = playerSnapshot();
        snapshot.put("sendNs", System.nanoTime());
        snapshot.put("origin", StackWalker.getInstance().walk(frames -> frames
            .filter(frame -> frame.getClassName().startsWith("net.minecraft.")
                || frame.getClassName().startsWith("io.github.bingkkni.noloadingscreen.core."))
            .limit(18).map(Object::toString).toList()));
        ORIGINS.put(packet, snapshot);
    }

    private static Map<String, Object> playerSnapshot() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("stage", WorldPreload.active() ? "PRELOADING" : (PlaceholderWorld.active() ? "PLACEHOLDER" : "LIVE"));
        var player = Minecraft.getInstance().player;
        if (player != null) {
            result.put("playerTick", player.tickCount);
            result.put("playerX", Double.toString(player.getX()));
            result.put("playerY", Double.toString(player.getY()));
            result.put("playerZ", Double.toString(player.getZ()));
            result.put("playerYaw", Float.toString(player.getYRot()));
            result.put("playerPitch", Float.toString(player.getXRot()));
            result.put("playerOnGround", player.onGround());
            result.put("playerHorizontalCollision", player.horizontalCollision);
        }
        return result;
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
        String type = message.getClass().getSimpleName();
        if (message instanceof ServerboundMovePlayerPacket || type.startsWith("Serverbound") || type.equals("ClientIntentionPacket")) {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("sequence", SEQUENCE.incrementAndGet());
            record.put("wireNs", System.nanoTime());
            record.put("channel", context.channel().id().asLongText());
            record.put("packet", type);
            record.put("cycle", cycle);
            record.put("wirePlayer", playerSnapshot());
            if (message instanceof ServerboundMovePlayerPacket packet) {
                if (packet.hasPosition()) positions++;
                record.put("x", Double.toString(packet.getX(0)));
                record.put("y", Double.toString(packet.getY(0)));
                record.put("z", Double.toString(packet.getZ(0)));
                record.put("yaw", Float.toString(packet.getYRot(0)));
                record.put("pitch", Float.toString(packet.getXRot(0)));
                record.put("onGround", packet.isOnGround());
                record.put("horizontalCollision", packet.horizontalCollision());
                record.put("hasPosition", packet.hasPosition());
                record.put("hasRotation", packet.hasRotation());
                record.put("positionsSinceTickEnd", positions);
                record.put("duplicatePosition", packet.hasPosition() && positions > 1);
                record.put("invalidNumericValues", Double.isNaN(packet.getX(0)) || Double.isNaN(packet.getY(0))
                    || Double.isNaN(packet.getZ(0)) || !Float.isFinite(packet.getYRot(0)) || !Float.isFinite(packet.getXRot(0)));
                record.put("send", ORIGINS.remove(packet));
            }
            synchronized (FILE_LOCK) {
                Files.writeString(Path.of("world-packets.jsonl"), JSON.toJson(record) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
            if (type.equals("ServerboundClientTickEndPacket")) { cycle++; positions = 0; }
        }
        super.write(context, message, promise);
    }
}
