package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Checks real language-pack mounting and settings rendering with only bundled resource modules. */
public final class ResourceGpuVerification {
	private static int language;
	private static int frames;
	private static boolean started;
	private static boolean finished;

	private ResourceGpuVerification() {}

	public static void afterFrame(final Minecraft client) {
		if (finished || ClientUi.overlay(client) != null) return;
		if (!started) {
			if (!(ClientUi.screen(client) instanceof TitleScreen)) return;
			if (FabricLoader.getInstance().isModLoaded("fabric-api")) {
				throw new AssertionError("Resource verification must run without the full Fabric API bundle");
			}
			started = true;
			openLanguage(client, "en_us", "NoLoadingScreen Settings");
			return;
		}
		if (!(ClientUi.screen(client) instanceof NoLoadingScreenOptionsScreen)) {
			throw new AssertionError("Settings screen was replaced before rendering completed");
		}
		if (++frames < 6) return;
		if (language++ == 0) {
			openLanguage(client, "zh_cn", "NoLoadingScreen \u8bbe\u7f6e");
			return;
		}
		finished = true;
		NoLoadingScreen.LOGGER.info("ResourceGpuVerification PASSED: English and Chinese settings rendered with bundled resource modules");
		client.stop();
	}

	private static void openLanguage(final Minecraft client, final String code, final String expectedTitle) {
		client.options.languageCode = code;
		client.getLanguageManager().setSelected(code);
		client.getLanguageManager().onResourceManagerReload(client.getResourceManager());
		String title = Component.translatable("noloadingscreen.options.title").getString();
		if (!expectedTitle.equals(title)) {
			throw new AssertionError("Missing " + code + " mod resources: " + title);
		}
		String tooltip = Component.translatable("noloadingscreen.option.immersiveMode.tooltip").getString();
		if (!tooltip.contains("\n")) throw new AssertionError("Immersive tooltip lost its explicit line break");
		ClientUi.setScreen(client, new NoLoadingScreenOptionsScreen(new TitleScreen()));
		frames = 0;
	}
}
