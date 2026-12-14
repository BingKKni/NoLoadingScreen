package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;

/** 客户端离线注册表解码适配，由调用方提供内置注册表。 */
public final class RegistryLoader {
	private RegistryLoader() {}
	// 单独打开原版数据包，不触碰游戏自身资源仓库
	public static CloseableResourceManager vanillaData() {
		return new MultiPackResourceManager(PackType.SERVER_DATA, List.of(ServerPacksSource.createVanillaPackSource()));
	}
	public static RegistryAccess.Frozen load(ResourceManager resources, RegistryAccess.Frozen builtins) {
		return RegistryDataLoader.load(resources, builtins.listRegistries().toList(),
			RegistryDataLoader.SYNCHRONIZED_REGISTRIES, Runnable::run).join();
	}
}
