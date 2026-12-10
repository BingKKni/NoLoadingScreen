package io.github.bingkkni.noloadingscreen.mpserver;

import java.util.function.BiFunction;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Commands run on the real dedicated server thread. */
public final class ServerControlDispatch {
	private static MinecraftServer currentServer;
	private static Connection pendingReconfigConnection;
	private static int reconfigCountdownTicks;

	private ServerControlDispatch() {}

	public static void onServerTick(final MinecraftServer server) {
		currentServer = server;
		if (pendingReconfigConnection != null) {
			if (reconfigCountdownTicks > 0) {
				reconfigCountdownTicks--;
			} else if (pendingReconfigConnection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl cfg) {
				pendingReconfigConnection = null;
				cfg.returnToWorld();
			} else if (!pendingReconfigConnection.isConnected()) {
				pendingReconfigConnection = null;
			}
		}
		ConfigurationHold.tick();
		ServerSocketHub.tick(server, ServerControlDispatch::execute);
	}

	public static String handleOnTick(final String cmd, final BiFunction<MinecraftServer, String, String> fn) {
		return fn.apply(currentServer, cmd);
	}

	private static String execute(final MinecraftServer server, final String line) {
		String[] parts = line.split("\\s+");
		String op = parts[0];
		if ("PING".equals(op)) {
			return "OK READY";
		}
		if ("STOP".equals(op)) {
			server.halt(false);
			return "OK STOPPING";
		}
		if ("HOLD_NEXT".equals(op)) { ConfigurationHold.arm(); return "OK ARMED"; }
		if ("HOLD_STATUS".equals(op)) return "OK " + ConfigurationHold.status();
		if ("RELEASE".equals(op)) { ConfigurationHold.release(); return "OK RELEASED"; }
		String playerName = parts.length > 1 ? parts[1] : "";
		ServerPlayer player = server.getPlayerList().getPlayerByName(playerName);
		if (player == null) {
			return "ERR NO_PLAYER " + playerName;
		}
		try {
			if ("IDENTITY".equals(op)) {
                return "OK " + System.getProperty("nls.server.identity", "dedicated") + " "
                    + player.getUUID() + " " + player.getX() + " " + player.getY() + " " + player.getZ();
            }
            if ("SETUP_HUD".equals(op)) {
				player.sendSystemMessage(Component.literal("NLS_MP_CHAT_KEEP"));
				player.connection.send(new ClientboundSetTitlesAnimationPacket(0, 600, 20));
				player.connection.send(new ClientboundSetTitleTextPacket(Component.literal("NLS_MP_TITLE_KEEP")));
				ServerPlatform.selectFirstSlot(player);
				player.getInventory().setItem(0, new ItemStack(Items.EMERALD, 5));
				return "OK HUD";
			}
			if ("DIM".equals(op)) {
				ServerLevel dest = ServerSocketHub.resolveDimension(server, parts[2]);
				ServerSocketHub.prepareSafePlatform(dest);
				ServerPlatform.teleport(player, dest);
				return "OK DIM " + parts[2];
			}
			if ("RECONFIGURE".equals(op)) {
				Connection conn = server.getConnection().getConnections().stream()
					.filter(connection -> connection.getPacketListener() == player.connection)
					.findFirst().orElseThrow();
				player.connection.switchToConfig();
				pendingReconfigConnection = conn;
				reconfigCountdownTicks = 40;
				return "OK RECONFIGURE";
			}
			if ("KICK".equals(op)) {
				player.connection.disconnect(Component.literal("NLS_KICK_REASON_OK"));
				return "OK KICKED";
			}
		} catch (Exception e) {
			e.printStackTrace();
			return "ERR " + e.getMessage();
		}
		return "ERR UNKNOWN " + op;
	}
}
