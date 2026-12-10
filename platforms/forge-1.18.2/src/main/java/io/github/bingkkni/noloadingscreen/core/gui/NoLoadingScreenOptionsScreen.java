package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.TooltipAccessor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.OptionsSubScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** Two-column vanilla options screen with centered scenario group headers (1.18.2). */
public class NoLoadingScreenOptionsScreen extends OptionsSubScreen {
	private final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
	private CategoryOptionsList list;

	public NoLoadingScreenOptionsScreen(final Screen lastScreen) {
		super(lastScreen, Minecraft.getInstance().options, new TranslatableComponent("noloadingscreen.options.title"));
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
			new Button(
				this.width / 2 - 100,
				this.height - 27,
				200,
				20,
				CommonComponents.GUI_DONE,
				button -> this.onClose()
			)
		);
	}

	private void addCategoryHeader(final String categoryKey) {
		this.list.addCategoryHeader(new TranslatableComponent("noloadingscreen.options.category." + categoryKey));
	}

	private void addTogglePair(
		final IntFunction<AbstractWidget> leftFactory,
		final IntFunction<AbstractWidget> rightFactory
	) {
		int leftX = this.width / 2 - 155;
		int rightX = leftX + 160;
		this.list.addWidgetPair(leftFactory.apply(leftX), rightFactory.apply(rightX));
	}

	private IntFunction<AbstractWidget> toggle(
		final String key, final boolean value, final Consumer<Boolean> change
	) {
		List<FormattedCharSequence> tooltip = this.font.split(
			new TranslatableComponent("noloadingscreen.option." + key + ".tooltip"),
			200
		);
		Component label = new TranslatableComponent("noloadingscreen.option." + key);
		return x -> CycleButton.onOffBuilder(value)
			.withTooltip(val -> tooltip)
			.create(x, 0, 150, 20, label, (button, newValue) -> change.accept(newValue));
	}

	@Override
	public void render(final PoseStack poseStack, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(poseStack);
		this.list.render(poseStack, mouseX, mouseY, partialTick);
		GuiComponent.drawCenteredString(poseStack, this.font, this.title, this.width / 2, 15, 0xFFFFFFFF);
		super.render(poseStack, mouseX, mouseY, partialTick);
		List<FormattedCharSequence> tooltip = this.list.findHoveredTooltip(mouseX, mouseY);
		if (tooltip != null) {
			this.renderTooltip(poseStack, tooltip, mouseX, mouseY);
		}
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

		@Nullable List<FormattedCharSequence> findHoveredTooltip(final int mouseX, final int mouseY) {
			if (!this.isMouseOver(mouseX, mouseY)) return null;
			Row row = this.getEntryAtPosition(mouseX, mouseY);
			return row != null ? row.hoveredTooltip(mouseX, mouseY) : null;
		}

		@Override
		public int getRowWidth() {
			return 400;
		}

		@Override
		protected int getScrollbarPosition() {
			return super.getScrollbarPosition() + 32;
		}

		abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
			@Nullable List<FormattedCharSequence> hoveredTooltip(final int mouseX, final int mouseY) {
				return null;
			}
		}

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
				final PoseStack poseStack, final int index, final int top, final int left,
				final int width, final int height, final int mouseX, final int mouseY,
				final boolean hovered, final float partialTick
			) {
				GuiComponent.drawCenteredString(
					poseStack, this.font, this.label, this.screenWidth / 2, top + (height - 9) / 2 + 2, 0xFFFFFFFF
				);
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
				final PoseStack poseStack, final int index, final int top, final int left,
				final int width, final int height, final int mouseX, final int mouseY,
				final boolean hovered, final float partialTick
			) {
				for (AbstractWidget widget : this.widgets) {
					widget.y = top;
					widget.render(poseStack, mouseX, mouseY, partialTick);
				}
			}

			@Override
			@Nullable List<FormattedCharSequence> hoveredTooltip(final int mouseX, final int mouseY) {
				for (AbstractWidget widget : this.widgets) {
					if (widget.isMouseOver(mouseX, mouseY) && widget instanceof TooltipAccessor accessor) {
						return accessor.getTooltip();
					}
				}
				return null;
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
