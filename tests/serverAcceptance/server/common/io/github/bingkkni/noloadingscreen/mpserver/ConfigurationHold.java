package io.github.bingkkni.noloadingscreen.mpserver;

import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/** Pauses one real server configuration handshake to make cancellation reproducible. */
public final class ConfigurationHold {
    private static boolean armed;
    private static ServerConfigurationPacketListenerImpl held;
    private static int remaining;
    public static synchronized void arm() { armed = true; }
    public static synchronized boolean capture(ServerConfigurationPacketListenerImpl listener) {
        if (!armed) return false;
        armed = false;
        held = listener;
        remaining = 400;
        System.out.println("[server-acceptance] CONFIGURATION_HELD");
        return true;
    }
    public static synchronized String status() { return held == null ? "IDLE" : "HELD"; }
    public static synchronized void tick() { if (held != null && --remaining == 0) release(); }
    public static synchronized void release() {
        var listener = held;
        held = null;
        if (listener != null) listener.startConfiguration();
    }
}
