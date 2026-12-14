package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.core.RegistryAccess;

/** 1.18.2–1.19.2 占位场景内置客户端注册表加载器。 */
public final class RegistryLoader {
	private RegistryLoader() {}

	public static RegistryAccess.Frozen load() {
		return RegistryAccess.builtinCopy().freeze();
	}
}
