package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** 1.21.1 NeoForge 客户端入口与配置界面注册。 */
@Mod(value = NoLoadingScreen.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeBootstrap {
	public NeoForgeBootstrap(final ModContainer container) {
		NoLoadingScreen.initialize();
		container.registerExtensionPoint(
			IConfigScreenFactory.class,
			(mod, parent) -> new NoLoadingScreenOptionsScreen(parent)
		);
	}
}
