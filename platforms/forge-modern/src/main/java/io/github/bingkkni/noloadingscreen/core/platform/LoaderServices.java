package io.github.bingkkni.noloadingscreen.core.platform;

import java.nio.file.Path;
import java.util.Optional;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.LoadingModList;

/** Forge 加载器服务适配，基于早期发现元数据查询模组信息。 */
public final class LoaderServices {
	private LoaderServices() {}

	public static String sodiumFluidRenderer() {
		return "net.caffeinemc.mods.sodium.forge.render.FluidRendererImpl";
	}

	// Forge 在 ServerLifecycleHooks 开放登录前会拒绝握手，禁止提前本地连接
	public static boolean allowsEarlyLocalConnection() {
		return false;
	}

	public static Path configDirectory() {
		return FMLPaths.CONFIGDIR.get();
	}

	public static boolean isModLoaded(final String id) {
		return modVersion(id).isPresent();
	}

	public static Optional<String> modVersion(final String id) {
		return Optional.ofNullable(LoadingModList.getModFileById(id))
			.flatMap(file -> file.getMods().stream().filter(mod -> id.equals(mod.getModId())).findFirst())
			.map(mod -> mod.getVersion().toString());
	}
}
