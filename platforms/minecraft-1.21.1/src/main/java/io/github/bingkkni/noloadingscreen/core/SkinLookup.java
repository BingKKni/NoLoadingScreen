package io.github.bingkkni.noloadingscreen.core;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.resources.PlayerSkin;

/** 1.21.1 包装原版皮肤提供器及其加载 Future 的就绪状态。 */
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
