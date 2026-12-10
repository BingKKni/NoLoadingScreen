package io.github.bingkkni.noloadingscreen.core;

import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.client.world.ClientWorld;

/** Implemented on 1.16.5 ClientWorld so a preloaded scene can adopt real network handles in place. */
public interface PromotableClientWorld {
	void nls$promote(
		ClientPlayNetHandler realListener,
		ClientWorld.ClientWorldInfo realData,
		int effectiveChunkRadius
	);
}
