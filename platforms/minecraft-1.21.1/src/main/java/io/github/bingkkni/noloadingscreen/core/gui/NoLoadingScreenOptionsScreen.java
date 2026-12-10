package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** Two-column 1.21.1 options screen with centered scenario group headers. */
public class NoLoadingScreenOptionsScreen extends OptionsSubScreen {
	private static final int ROW_WIDTH = 310;
	private static final int HEADER_HEIGHT = 20;

	private final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();

	public NoLoadingScreenOptionsScreen(final Screen lastScreen) {
		super(lastScreen, Minecraft.getInstance().options, Component.translatable("noloadingscreen.options.title"));
	}

	@Override
	protected void addOptions() {
		addCategoryHeader("master");
		this.list.addSmall(
			toggle("enabled", config.enabled, value -> config.enabled = value),
			toggle("loadingOverlay", config.loadingOverlay, value -> config.loadingOverlay = value)
		);

		config.normalize();
		addCategoryHeader("singleplayer");
		this.list.addSmall(
			toggle("loadWorld", config.loadWorld, value -> config.setLoadWorld(value)),
			toggle("preloadMode", config.loadWorld && config.preloadMode, value -> config.setPreloadMode(value))
		);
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

	private static final class CenteredHeaderWidget extends AbstractWidget {
		private final Font font;

		private CenteredHeaderWidget(final Component message, final Font font) {
			super(0, 0, ROW_WIDTH, HEADER_HEIGHT, message);
			this.font = font;
			this.active = false;
		}

		@Override
		protected void renderWidget(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
			int centerX = this.getX() + this.getWidth() / 2;
			int textY = this.getY() + (this.getHeight() - 9) / 2 + 2;
			graphics.drawCenteredString(this.font, this.getMessage(), centerX, textY, 0xFFFFFFFF);
		}

		@Override
		protected void updateWidgetNarration(final NarrationElementOutput output) {
			this.defaultButtonNarrationText(output);
		}
	}
}
