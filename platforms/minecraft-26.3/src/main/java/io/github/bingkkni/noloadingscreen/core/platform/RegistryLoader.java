package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;

/** 26.3 客户端注册表数据加载适配。 */
public final class RegistryLoader {
	private RegistryLoader() {}
	// 26.3 通过 fullResources() 取原版数据包完整资源层
	public static CloseableResourceManager vanillaData() {
		return new MultiPackResourceManager(PackType.SERVER_DATA, List.of(ServerPacksSource.createVanillaPackSource().fullResources()));
	}
	public static RegistryAccess.Frozen load(ResourceManager resources, RegistryAccess.Frozen builtins) {
		return RegistryDataLoader.load(resources, builtins.listRegistries().toList(),
			RegistryDataLoader.SYNCHRONIZED_REGISTRIES, Runnable::run).join();
	}
}
