package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.RegistryLoader;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import org.jspecify.annotations.Nullable;

/** Private vanilla client registries decoded without mutating global client registries (1.21.1). */
public final class PlaceholderRegistries {
	private static @Nullable CompletableFuture<RegistryAccess.Frozen> loading;

	private PlaceholderRegistries() {}

	public static void preload() {
		if (loading != null || !NoLoadingScreenConfig.get().enabled) return;
		loading = CompletableFuture.supplyAsync(PlaceholderRegistries::load, ClientRuntime.backgroundExecutor())
			.exceptionally(failure -> {
				NoLoadingScreen.LOGGER.warn("Could not prepare local placeholder registries; early loading stays vanilla", failure);
				return null;
			});
	}

	public static RegistryAccess.@Nullable Frozen ready() {
		preload();
		return loading == null ? null : loading.getNow(null);
	}

	private static <T> Registry<T> copyRegistry(final Registry<T> source) {
		MappedRegistry<T> copy = new MappedRegistry<>(source.key(), source.registryLifecycle());
		source.holders().forEach(holder -> copy.register(
			holder.key(),
			holder.value(),
			source.registrationInfo(holder.key()).orElse(RegistrationInfo.BUILT_IN)
		));
		return copy.freeze();
	}

	private static <T> void bindPrivateTags(
		final ResourceManager resources, final RegistryAccess.RegistryEntry<T> entry
	) {
		ResourceKey<? extends Registry<T>> key = entry.key();
		Registry<T> registry = entry.value();
		TagLoader<Holder<T>> loader = new TagLoader<>(registry::getHolder, Registries.tagsDirPath(key));
		Map<TagKey<T>, List<Holder<T>>> tags = new HashMap<>();
		for (Map.Entry<ResourceLocation, Collection<Holder<T>>> loaded : loader.loadAndBuild(resources).entrySet()) {
			tags.put(TagKey.create(key, loaded.getKey()), List.copyOf(loaded.getValue()));
		}
		registry.bindTags(tags);
	}

	static RegistryAccess.Frozen load() {
		RegistryAccess.Frozen builtins = new RegistryAccess.ImmutableRegistryAccess(
			BuiltInRegistries.REGISTRY.stream().map(PlaceholderRegistries::copyRegistry).toList()
		).freeze();
		try (var resources = RegistryLoader.vanillaData()) {
			builtins.registries().forEach(entry -> bindPrivateTags(resources, entry));
			RegistryAccess.Frozen dynamic = RegistryLoader.load(resources, builtins);
			return new RegistryAccess.ImmutableRegistryAccess(
				Stream.concat(builtins.registries(), dynamic.registries())
			).freeze();
		}
	}
}
