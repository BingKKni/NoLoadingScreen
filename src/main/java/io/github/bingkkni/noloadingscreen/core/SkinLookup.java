package io.github.bingkkni.noloadingscreen.core;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.world.entity.player.PlayerSkin;

/** 包装原版皮肤供应器并直接追踪同一 Future 的完成状态。 */
public record SkinLookup(Supplier<PlayerSkin> vanilla, CompletableFuture<Optional<PlayerSkin>> future) implements Supplier<PlayerSkin> {
	@Override
	public PlayerSkin get() {
		return this.vanilla.get();
	}

	public boolean pending() {
		return !this.future.isDone();
	}
}
