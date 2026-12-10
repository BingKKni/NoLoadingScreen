package io.github.bingkkni.noloadingscreen.core;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.resources.PlayerSkin;

/** Readiness of the exact future captured by vanilla's skin supplier (1.21.1). */
public record SkinLookup(Supplier<PlayerSkin> vanilla, CompletableFuture<PlayerSkin> future)
	implements Supplier<PlayerSkin> {
	@Override
	public PlayerSkin get() {
		return this.vanilla.get();
	}

	public boolean pending() {
		return !this.future.isDone();
	}
}
