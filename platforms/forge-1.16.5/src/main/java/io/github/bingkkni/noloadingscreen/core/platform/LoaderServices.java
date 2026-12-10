package io.github.bingkkni.noloadingscreen.core.platform;

import java.nio.file.Path;
import java.util.Optional;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;

/** Forge 1.16.5 discovery metadata queries, usable before ModList initialization. */
public final class LoaderServices {
	private LoaderServices() {}

	public static String sodiumFluidRenderer() {
		return null;
	}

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
		LoadingModList list = LoadingModList.get();
		if (list == null) return Optional.empty();
		ModFileInfo file = list.getModFileById(id);
		if (file == null) return Optional.empty();
		for (IModInfo mod : file.getMods()) {
			if (id.equals(mod.getModId())) {
				return Optional.of(mod.getVersion().toString());
			}
		}
		return Optional.empty();
	}
}
