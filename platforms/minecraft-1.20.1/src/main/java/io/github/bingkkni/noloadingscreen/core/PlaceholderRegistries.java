package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.RegistryLoader;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.RegistryAccess;
import org.jspecify.annotations.Nullable;

/** Private vanilla client registries, available before a WorldStem or server registry sync exists (1.18.2 - 1.20.1). */
public final class PlaceholderRegistries {
	private static @Nullable CompletableFuture<RegistryAccess.Frozen> loading;

	private PlaceholderRegistries() {}

	public static void preload() {
		if (loading != null || !NoLoadingScreenConfig.get().enabled) return;
		loading = CompletableFuture.supplyAsync(RegistryLoader::load, ClientRuntime.backgroundExecutor())
			.exceptionally(failure -> {
				NoLoadingScreen.LOGGER.warn("Could not prepare local placeholder registries; early loading stays vanilla", failure);
				return null;
			});
	}

	public static RegistryAccess.@Nullable Frozen ready() {
		preload();
		return loading == null ? null : loading.getNow(null);
	}
}
