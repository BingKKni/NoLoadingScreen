package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;

/** 1.21.1 原版数据包与同步动态注册表加载适配。 */
public final class RegistryLoader {
	private RegistryLoader() {}

	public static CloseableResourceManager vanillaData() {
		return new MultiPackResourceManager(
			PackType.SERVER_DATA,
			List.of(ServerPacksSource.createVanillaPackSource())
		);
	}

	public static RegistryAccess.Frozen load(
		final ResourceManager resources, final RegistryAccess.Frozen builtins
	) {
		return RegistryDataLoader.load(
			resources,
			builtins,
			RegistryDataLoader.SYNCHRONIZED_REGISTRIES
		);
	}
}
