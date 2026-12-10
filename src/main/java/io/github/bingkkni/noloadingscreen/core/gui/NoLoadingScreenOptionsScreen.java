package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** Two-column vanilla options screen with centered scenario group headers. */
public class NoLoadingScreenOptionsScreen extends OptionsSubScreen {
	private static final int ROW_WIDTH = 310;
	private static final int HEADER_HEIGHT = 20;

	private final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
	private OptionInstance<Boolean> immersiveOption;

	public NoLoadingScreenOptionsScreen(final Screen lastScreen) {
		super(lastScreen, Minecraft.getInstance().options, Component.translatable("noloadingscreen.options.title"));
	}

	@Override
	protected void addOptions() {
		config.normalize();

		addCategoryHeader("master");
		this.list.addSmall(
			toggle("enabled", config.enabled, value -> config.enabled = value),
			toggle("loadingOverlay", config.loadingOverlay, value -> config.loadingOverlay = value)
		);

		addCategoryHeader("singleplayer");
		OptionInstance<Boolean> loadWorldOption = toggle("loadWorld", config.loadWorld, value -> {
			config.setLoadWorld(value);
			syncImmersiveOption();
		});
		this.immersiveOption = toggle(
			"immersiveMode",
			config.loadWorld && config.immersiveMode,
			value -> config.setImmersiveMode(value)
		);
		this.list.addSmall(loadWorldOption, this.immersiveOption);
		syncImmersiveOption();
		this.list.addSmall(
			toggle("loadNewDimension", config.loadNewDimension, value -> config.loadNewDimension = value),
			toggle("saveWorld", config.saveWorld, value -> config.saveWorld = value)
		);

		addCategoryHeader("multiplayer");
		this.list.addSmall(
			toggle("joinServer", config.joinServer, value -> config.joinServer = value),
			toggle("loadNewWorld", config.loadNewWorld, value -> config.loadNewWorld = value)
		);
	}

	@SuppressWarnings("unchecked")
	private void syncImmersiveOption() {
		if (this.immersiveOption == null) return;
		if (!config.loadWorld) {
			config.immersiveMode = false;
			this.immersiveOption.set(Boolean.FALSE);
		}
		if (this.list == null) return;
		AbstractWidget widget = this.list.findOption(this.immersiveOption);
		if (widget != null) {
			if (!config.loadWorld && widget instanceof CycleButton<?> cycleButton) {
				((CycleButton<Boolean>) cycleButton).setValue(Boolean.FALSE);
			}
			widget.active = config.loadWorld;
		}
	}

	private void addCategoryHeader(final String categoryKey) {
		Component label = Component.translatable("noloadingscreen.options.category." + categoryKey);
		this.list.addSmall(new CenteredHeaderWidget(label, this.font), null);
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

	private static final class CenteredHeaderWidget extends AbstractStringWidget {
		private CenteredHeaderWidget(final Component message, final Font font) {
			super(0, 0, ROW_WIDTH, HEADER_HEIGHT, message, font);
			this.active = false;
		}

		@Override
		public void visitLines(final ActiveTextCollector collector) {
			Font font = this.getFont();
			Component message = this.getMessage();
			int textX = this.getX() + (this.getWidth() - font.width(message)) / 2;
			int textY = this.getY() + (this.getHeight() - 9) / 2 + 2;
			collector.accept(textX, textY, message.getVisualOrderText());
		}
	}
}
