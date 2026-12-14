package io.github.bingkkni.noloadingscreen.core;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** 供登录时将预加载合成 ClientLevel 原地晋升为真实世界。 */
public interface PromotableClientLevel {
	void nls$promote(
		ClientPacketListener connection,
		ClientLevel.ClientLevelData levelData,
		int serverChunkRadius,
		int serverSimulationDistance
	);
}
