package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.util.registry.DynamicRegistries;

/** Asynchronously warms an isolated builtin DynamicRegistries.Impl before entering a world (1.16.5). */
public final class PlaceholderRegistries {
	@Nullable
	private static CompletableFuture<DynamicRegistries.Impl> loading;

	private PlaceholderRegistries() {}

	public static void preload() {
		if (loading != null || !NoLoadingScreenConfig.get().enabled) return;
		loading = CompletableFuture.supplyAsync(
			new Supplier<DynamicRegistries.Impl>() {
				@Override
				public DynamicRegistries.Impl get() {
					return DynamicRegistries.builtin();
				}
			},
			ClientRuntime.backgroundExecutor()
		).exceptionally(new Function<Throwable, DynamicRegistries.Impl>() {
			@Override
			public DynamicRegistries.Impl apply(final Throwable failure) {
				NoLoadingScreen.LOGGER.warn(
					"Could not prepare local placeholder registries; early loading stays vanilla",
					failure
				);
				return null;
			}
		});
	}

	@Nullable
	public static DynamicRegistries.Impl ready() {
		preload();
		return loading == null ? null : loading.getNow(null);
	}
}
