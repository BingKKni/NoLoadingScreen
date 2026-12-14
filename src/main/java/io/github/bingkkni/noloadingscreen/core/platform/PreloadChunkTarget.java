package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;

/** 占位连接预装区块回调，绕过在线会话登录态前提。 */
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
