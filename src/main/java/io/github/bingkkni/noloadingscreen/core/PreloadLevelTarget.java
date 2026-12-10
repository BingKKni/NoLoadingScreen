package io.github.bingkkni.noloadingscreen.core;

import net.minecraft.client.multiplayer.ClientLevel;

/** Internal bridge allowing synthetic placeholder listeners to bind their ClientLevel target. */
public interface PreloadLevelTarget {
	void nls$bindLevel(ClientLevel level);
}
