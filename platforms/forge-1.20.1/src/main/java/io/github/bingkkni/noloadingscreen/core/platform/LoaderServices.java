package io.github.bingkkni.noloadingscreen.core.platform;

import java.nio.file.Path;
import java.util.Optional;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.LoadingModList;

/** Uses Forge discovery metadata, available before runtime ModList and mod constructors. */
public final class LoaderServices {
	private LoaderServices() {}

	public static String sodiumFluidRenderer() {
		return "net.caffeinemc.mods.sodium.forge.render.FluidRendererImpl";
	}

	/** Forge rejects handshakes until ServerLifecycleHooks opens logins; keep real readiness wait. */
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
