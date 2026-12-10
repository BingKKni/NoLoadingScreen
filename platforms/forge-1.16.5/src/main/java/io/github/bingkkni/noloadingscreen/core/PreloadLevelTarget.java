package io.github.bingkkni.noloadingscreen.core;

import net.minecraft.client.world.ClientWorld;

/** Binds a preloaded ClientWorld directly onto ClientPlayNetHandler for off-thread chunk mounting (1.16.5). */
public interface PreloadLevelTarget {
	void nls$bindLevel(ClientWorld level);
}
