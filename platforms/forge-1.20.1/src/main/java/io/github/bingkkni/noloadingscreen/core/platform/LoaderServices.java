package io.github.bingkkni.noloadingscreen.core.platform;

import java.nio.file.Path;
import java.util.Optional;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.LoadingModList;

/** Forge 加载器服务，基于早期发现期元数据查询模组与配置路径。 */
public final class LoaderServices {
	private LoaderServices() {}

	public static String sodiumFluidRenderer() {
		return "net.caffeinemc.mods.sodium.forge.render.FluidRendererImpl";
	}

	// Forge 在 ServerLifecycleHooks 放行前会拒绝登录，保留真实就绪等待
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
		return Optional.ofNullable(LoadingModList.get())
			.map(list -> list.getModFileById(id))
			.flatMap(file -> file.getMods().stream().filter(mod -> id.equals(mod.getModId())).findFirst())
			.map(mod -> mod.getVersion().toString());
	}
}
