package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;

/** Builds an isolated client RegistryAccess.Frozen with vanilla DimensionType, Biome, and DamageType registries (1.20.1). */
public final class RegistryLoader {
	private RegistryLoader() {}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static RegistryAccess.Frozen load() {
		HolderLookup.Provider lookup = VanillaRegistries.createLookup();
		java.util.List<Registry<?>> copies = new java.util.ArrayList<>();
		for (Registry<?> builtin : BuiltInRegistries.REGISTRY) {
			copies.add(copyBuiltin((Registry) builtin));
		}
		for (RegistryDataLoader.RegistryData<?> data : RegistryDataLoader.WORLDGEN_REGISTRIES) {
			ResourceKey key = data.key();
			if (!BuiltInRegistries.REGISTRY.containsKey(key.location())) {
				lookup.lookup(key).ifPresent(registryLookup -> copies.add(copyLookup(key, (HolderLookup.RegistryLookup) registryLookup)));
			}
		}
		return new RegistryAccess.ImmutableRegistryAccess(copies).freeze();
	}

	private static <T> Registry<T> copyBuiltin(final Registry<T> source) {
		MappedRegistry<T> copy = new MappedRegistry<>(source.key(), source.registryLifecycle());
		source.holders().forEach(holder ->
			copy.register(holder.key(), holder.value(), source.lifecycle(holder.value()))
		);
		java.util.Map<net.minecraft.tags.TagKey<T>, java.util.List<net.minecraft.core.Holder<T>>> tagMap = new java.util.HashMap<>();
		source.getTags().forEach(pair -> {
			java.util.List<net.minecraft.core.Holder<T>> list = new java.util.ArrayList<>();
			pair.getSecond().forEach(h -> copy.getHolder(h.unwrapKey().orElseThrow()).ifPresent(list::add));
			tagMap.put(pair.getFirst(), list);
		});
		if (!tagMap.isEmpty()) copy.bindTags(tagMap);
		return copy.freeze();
	}

	private static <T> Registry<T> copyLookup(final ResourceKey<? extends Registry<T>> key, final HolderLookup.RegistryLookup<T> source) {
		MappedRegistry<T> copy = new MappedRegistry<>(key, source.registryLifecycle());
		source.listElements().forEach(holder ->
			copy.register(holder.key(), holder.value(), source.registryLifecycle())
		);
		java.util.Map<net.minecraft.tags.TagKey<T>, java.util.List<net.minecraft.core.Holder<T>>> tagMap = new java.util.HashMap<>();
		source.listTags().forEach(named -> {
			java.util.List<net.minecraft.core.Holder<T>> list = new java.util.ArrayList<>();
			named.forEach(h -> copy.getHolder(h.unwrapKey().orElseThrow()).ifPresent(list::add));
			tagMap.put(named.key(), list);
		});
		if (!tagMap.isEmpty()) copy.bindTags(tagMap);
		return copy.freeze();
	}
}
