package io.github.bingkkni.noloadingscreen.mpserver;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class ServerPlatform {
    public static void selectFirstSlot(ServerPlayer player) { player.getInventory().selected = 0; }
    public static void teleport(ServerPlayer player, ServerLevel destination) {
        player.teleportTo(destination, 8.5, 80.0, 8.5, 0.0F, 0.0F);
    }
}
