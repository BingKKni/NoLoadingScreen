package io.github.bingkkni.noloadingscreen.core.platform;

import java.nio.file.Path;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;

/** Fabric 加载器路径与模组元数据适配，其他加载器编译时替换。 */
public final class LoaderServices {
	private LoaderServices() {}

	public static String sodiumFluidRenderer() {
		return "net.caffeinemc.mods.sodium.fabric.render.FluidRendererImpl";
	}

	// Fabric 允许提前排队本地握手，带登录门控的加载器需返回 false
	public static boolean allowsEarlyLocalConnection() {
		return true;
	}

	public static Path configDirectory() {
		return FabricLoader.getInstance().getConfigDir();
	}

	public static boolean isModLoaded(final String id) {
		return FabricLoader.getInstance().isModLoaded(id);
	}

	public static Optional<String> modVersion(final String id) {
		return FabricLoader.getInstance().getModContainer(id)
			.map(mod -> mod.getMetadata().getVersion().getFriendlyString());
	}
}
