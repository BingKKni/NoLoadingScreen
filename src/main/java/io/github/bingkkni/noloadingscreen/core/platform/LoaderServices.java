package io.github.bingkkni.noloadingscreen.core.platform;

import java.nio.file.Path;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;

/** Loader-owned paths and metadata. Replaced at compile time by other loader builds. */
public final class LoaderServices {
	private LoaderServices() {}

	public static String sodiumFluidRenderer() {
		return "net.caffeinemc.mods.sodium.fabric.render.FluidRendererImpl";
	}

	/** Vanilla queues early local handshakes; loaders with a startup login gate must opt out. */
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
