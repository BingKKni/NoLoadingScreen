package io.github.bingkkni.noloadingscreen.core;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.tags.TagLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.bingkkni.noloadingscreen.core.platform.RegistryLoader;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import org.jspecify.annotations.Nullable;

/** 在 WorldStem 或服务端注册表就绪前提供私有的原版客户端注册表。 */
public final class PlaceholderRegistries {
	private static @Nullable CompletableFuture<RegistryAccess.Frozen> loading;

	private PlaceholderRegistries() {}

	// 后台预加载私有原版注册表，不触碰存档、数据包或全局标签
	public static void preload() {
		if (loading != null || !NoLoadingScreenConfig.get().enabled) return;
		loading = CompletableFuture.supplyAsync(PlaceholderRegistries::load, ClientRuntime.backgroundExecutor())
			.exceptionally(failure -> {
				NoLoadingScreen.LOGGER.warn("Could not prepare local placeholder registries; early loading stays vanilla", failure);
				return null;
			});
	}

	// 非阻塞获取已就绪注册表，避免阻塞渲染或网络线程
	public static RegistryAccess.@Nullable Frozen ready() {
		preload();
		return loading == null ? null : loading.getNow(null);
	}

	private static <T> Registry<T> copyRegistry(final Registry<T> source) {
		MappedRegistry<T> copy = new MappedRegistry<>(source.key(), source.registryLifecycle());
		source.listElements().forEach(holder -> copy.register(holder.key(), holder.value(),
			source.registrationInfo(holder.key()).orElse(RegistrationInfo.BUILT_IN)));
		return copy.freeze();
	}

	static RegistryAccess.Frozen load() {
		RegistryAccess.Frozen builtins = new RegistryAccess.ImmutableRegistryAccess(BuiltInRegistries.REGISTRY.stream()
			.map(PlaceholderRegistries::copyRegistry).toList()).freeze();
		try (var resources = RegistryLoader.vanillaData()) {
			// 仅向私有副本装载原版标签，不污染全局 BuiltInRegistries
			TagLoader.loadTagsForExistingRegistries(resources, builtins).forEach(Registry.PendingTags::apply);
			// 通过原版客户端解码器加载动态注册表，正确绑定引用与标签
			RegistryAccess.Frozen dynamic = RegistryLoader.load(resources, builtins);
			return new RegistryAccess.ImmutableRegistryAccess(Stream.concat(builtins.registries(), dynamic.registries())).freeze();
		}
	}
}
