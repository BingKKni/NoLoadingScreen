package io.github.bingkkni.noloadingscreen.core;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** Internal bridge allowing a preloaded synthetic ClientLevel to be promoted in place on login. */
public interface PromotableClientLevel {
	void nls$promote(
		ClientPacketListener connection,
		ClientLevel.ClientLevelData levelData,
		int serverChunkRadius,
		int serverSimulationDistance
	);
}
