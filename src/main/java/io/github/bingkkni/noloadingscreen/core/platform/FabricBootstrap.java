package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.fabricmc.api.ClientModInitializer;

/** Fabric 客户端入口，转发初始化到共享核心。 */
public final class FabricBootstrap implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		NoLoadingScreen.initialize();
	}
}
