package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.OptionsSubScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Two-column vanilla options screen with centered scenario group headers (1.20.1). */
public class NoLoadingScreenOptionsScreen extends OptionsSubScreen {
	private final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
	private CategoryOptionsList list;

	public NoLoadingScreenOptionsScreen(final Screen lastScreen) {
		super(lastScreen, Minecraft.getInstance().options, Component.translatable("noloadingscreen.options.title"));
	}

	@Override
	protected void init() {
		this.list = new CategoryOptionsList(this.minecraft, this.width, this.height, 32, this.height - 32, 25, this.font);

		addCategoryHeader("master");
		addTogglePair(
			toggle("enabled", config.enabled, value -> config.enabled = value.booleanValue()),
			toggle("loadingOverlay", config.loadingOverlay, value -> config.loadingOverlay = value.booleanValue())
		);

		config.normalize();
		addCategoryHeader("singleplayer");
		addTogglePair(
			toggle("loadWorld", config.loadWorld, value -> config.setLoadWorld(value.booleanValue())),
			toggle("preloadMode", config.loadWorld && config.preloadMode, value -> config.setPreloadMode(value.booleanValue()))
		);
		addTogglePair(
			toggle("loadNewDimension", config.loadNewDimension, value -> config.loadNewDimension = value.booleanValue()),
			toggle("saveWorld", config.saveWorld, value -> config.saveWorld = value.booleanValue())
		);

		addCategoryHeader("multiplayer");
		addTogglePair(
			toggle("joinServer", config.joinServer, value -> config.joinServer = value.booleanValue()),
			toggle("loadNewWorld", config.loadNewWorld, value -> config.loadNewWorld = value.booleanValue())
		);

		this.addWidget(this.list);
		this.addRenderableWidget(
			Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
				.bounds(this.width / 2 - 100, this.height - 27, 200, 20)
				.build()
		);
	}

	private void addCategoryHeader(final String categoryKey) {
		this.list.addCategoryHeader(Component.translatable("noloadingscreen.options.category." + categoryKey));
	}

	private void addTogglePair(final OptionInstance<Boolean> left, final OptionInstance<Boolean> right) {
		int leftX = this.width / 2 - 155;
		int rightX = leftX + 160;
		this.list.addWidgetPair(
			left.createButton(this.options, leftX, 0, 150),
			right.createButton(this.options, rightX, 0, 150)
		);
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
	public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(graphics);
		this.list.render(graphics, mouseX, mouseY, partialTick);
		graphics.drawCenteredString(this.font, this.title, this.width / 2, 15, 0xFFFFFFFF);
		super.render(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public void removed() {
		config.save();
	}

	@Override
	public void onClose() {
		config.save();
		this.minecraft.setScreen(this.lastScreen);
	}

	private static final class CategoryOptionsList extends ContainerObjectSelectionList<CategoryOptionsList.Row> {
		private final Font font;

		private CategoryOptionsList(
			final Minecraft mc, final int width, final int height,
			final int y0, final int y1, final int itemHeight, final Font font
		) {
			super(mc, width, height, y0, y1, itemHeight);
			this.font = font;
			this.centerListVertically = false;
		}

		void addCategoryHeader(final Component label) {
			this.addEntry(new HeaderRow(this.width, this.font, label));
		}

		void addWidgetPair(final AbstractWidget left, final AbstractWidget right) {
			this.addEntry(new WidgetPairRow(List.of(left, right)));
		}

		@Override
		public int getRowWidth() {
			return 400;
		}

		@Override
		protected int getScrollbarPosition() {
			return super.getScrollbarPosition() + 32;
		}

		abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {}

		private static final class HeaderRow extends Row {
			private final int screenWidth;
			private final Font font;
			private final Component label;

			private HeaderRow(final int screenWidth, final Font font, final Component label) {
				this.screenWidth = screenWidth;
				this.font = font;
				this.label = label;
			}

			@Override
			public void render(
				final GuiGraphics graphics, final int index, final int top, final int left,
				final int width, final int height, final int mouseX, final int mouseY,
				final boolean hovered, final float partialTick
			) {
				graphics.drawCenteredString(this.font, this.label, this.screenWidth / 2, top + (height - 9) / 2 + 2, 0xFFFFFFFF);
			}

			@Override
			public List<? extends GuiEventListener> children() {
				return Collections.emptyList();
			}

			@Override
			public List<? extends NarratableEntry> narratables() {
				return Collections.emptyList();
			}
		}

		private static final class WidgetPairRow extends Row {
			private final List<AbstractWidget> widgets;

			private WidgetPairRow(final List<AbstractWidget> widgets) {
				this.widgets = widgets;
			}

			@Override
			public void render(
				final GuiGraphics graphics, final int index, final int top, final int left,
				final int width, final int height, final int mouseX, final int mouseY,
				final boolean hovered, final float partialTick
			) {
				for (AbstractWidget widget : this.widgets) {
					widget.setY(top);
					widget.render(graphics, mouseX, mouseY, partialTick);
				}
			}

			@Override
			public List<? extends GuiEventListener> children() {
				return this.widgets;
			}

			@Override
			public List<? extends NarratableEntry> narratables() {
				return this.widgets;
			}
		}
	}
}
