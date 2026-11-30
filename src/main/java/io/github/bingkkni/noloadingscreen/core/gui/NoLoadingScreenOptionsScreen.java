package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** Minimal single-column vanilla options screen exposing the two core toggles. */
public class NoLoadingScreenOptionsScreen extends OptionsSubScreen {
	private final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();

	public NoLoadingScreenOptionsScreen(final Screen lastScreen) {
		super(lastScreen, Minecraft.getInstance().options, Component.translatable("noloadingscreen.options.title"));
	}

	@Override
	protected void addOptions() {
		this.list.addBig(toggle("enabled", config.enabled, value -> config.enabled = value));
		this.list.addBig(toggle("loadingOverlay", config.loadingOverlay, value -> config.loadingOverlay = value));
	}

	private OptionInstance<Boolean> toggle(final String key, final boolean value, final Consumer<Boolean> change) {
		return OptionInstance.createBoolean(
			"noloadingscreen.option." + key,
			OptionInstance.cachedConstantTooltip(Component.translatable("noloadingscreen.option." + key + ".tooltip")),
			value,
			change::accept
		);
	}

	@Override
	public void onClose() {
		config.save();
		super.onClose();
	}
}
