package io.github.bingkkni.noloadingscreen.core.platform;

import java.nio.file.Path;
import java.util.Optional;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;

/** FML 4 loader paths and mod discovery available during Mixin plugin initialization. */
public final class LoaderServices {
	private LoaderServices() {}

	public static String sodiumFluidRenderer() {
		return "net.caffeinemc.mods.sodium.neoforge.render.FluidRendererImpl";
	}

	public static boolean allowsEarlyLocalConnection() {
		return true;
	}

	public static Path configDirectory() {
		return FMLPaths.CONFIGDIR.get();
	}

	public static boolean isModLoaded(final String id) {
		return modVersion(id).isPresent();
	}

	public static Optional<String> modVersion(final String id) {
		LoadingModList list = LoadingModList.get();
		if (list == null) return Optional.empty();
		return Optional.ofNullable(list.getModFileById(id))
			.flatMap(file -> file.getMods().stream().filter(mod -> id.equals(mod.getModId())).findFirst())
			.map(mod -> mod.getVersion().toString());
	}
}
