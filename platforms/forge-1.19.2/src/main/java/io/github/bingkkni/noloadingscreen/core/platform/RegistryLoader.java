package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.core.RegistryAccess;

/** Loads built-in client registries for synthetic placeholder scenes on Minecraft 1.18.2 - 1.19.2. */
public final class RegistryLoader {
	private RegistryLoader() {}

	public static RegistryAccess.Frozen load() {
		return RegistryAccess.builtinCopy().freeze();
	}
}
