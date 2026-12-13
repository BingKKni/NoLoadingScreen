package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;

/** Live packet callbacks assume login has initialized the current session. */
public interface PreloadChunkTarget {
	void nls$installPreloadChunk(ClientboundLevelChunkWithLightPacket packet);

	static void install(final ClientPacketListener listener, final ClientboundLevelChunkWithLightPacket packet) {
		if (listener.getConnection() instanceof PlaceholderConnection) {
			((PreloadChunkTarget) listener).nls$installPreloadChunk(packet);
		} else {
			listener.handleLevelChunkWithLight(packet);
		}
	}
}
