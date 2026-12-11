package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.Consumer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.network.chat.CommonComponents;

abstract class ScenarioOptionsScreen extends Screen {
	private final Screen lastScreen;
	protected final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
	private final boolean submenu;
	private final java.util.Map<Integer, Component> headers = new java.util.LinkedHashMap<>();

	protected ScenarioOptionsScreen(final Screen lastScreen, final String titleKey, final boolean submenu) {
		super(text(titleKey));
		this.lastScreen = lastScreen;
		this.submenu = submenu;
	}

	@Override
	protected final void init() {
		config.normalize();
		this.headers.clear();
		addScenarioOptions();
		int backWidth = Math.min(200, this.width - 20);
		Component label = this.submenu ? text("options.back") : CommonComponents.GUI_DONE;
		Component tooltip = this.submenu ? text("options.back.tooltip") : null;
		this.addRenderableWidget(button(this.width / 2 - backWidth / 2, this.height - 27, backWidth, label, tooltip, this::onClose));
	}

	protected abstract void addScenarioOptions();

	protected final void header(final String key, final int y) {
		this.headers.put(y, text("options.category." + key));
	}

	protected final void submenu(final String key, final int column, final int y, final Runnable open) {
		int buttonWidth = buttonWidth();
		this.addRenderableWidget(button(columnX(column, buttonWidth), y, buttonWidth,
			text("option." + key), text("option." + key + ".tooltip"), open));
	}

	protected final void toggle(final String key, final int column, final int y, final boolean value,
		final boolean active, final Consumer<Boolean> change) {
		int buttonWidth = buttonWidth();
		int x = columnX(column, buttonWidth);
		Component tooltip = text("option." + key + ".tooltip");
		BooleanToggle widget = new BooleanToggle(x, y, buttonWidth, key, tooltip, value, change);
		widget.active = active;
		this.addRenderableWidget(widget);
	}

	private int buttonWidth() {
		return Math.min(150, (this.width - 20) / 2);
	}

	private int columnX(final int column, final int buttonWidth) {
		return this.width / 2 + (column == 0 ? -buttonWidth - 5 : 5);
	}

	private Button button(final int x, final int y, final int width, final Component label,
		final Component tooltip, final Runnable action) {
		return new Button(x, y, width, 20, label, ignored -> action.run(),
			(ignored, graphics, mouseX, mouseY) -> {
				if (tooltip != null) renderTooltip(graphics, tooltip, mouseX, mouseY);
			});
	}

	@Override
	public void render(final PoseStack graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(graphics);
		drawCenteredString(graphics, this.font, this.title, this.width / 2, 15, 0xFFFFFFFF);
		this.headers.forEach((y, label) -> drawCenteredString(graphics, this.font, label, this.width / 2, y, 0xFFFFFFFF));
		super.render(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public void removed() {
		config.save();
	}

	@Override
	public void onClose() {
		config.normalize();
		config.save();
		ClientUi.setScreen(this.minecraft, this.lastScreen);
	}

	private static Component text(final String key) {
		return new TranslatableComponent("noloadingscreen." + key);
	}

	private final class BooleanToggle extends Button {
		private final String key;
		private final Consumer<Boolean> change;
		private boolean value;

		private BooleanToggle(final int x, final int y, final int width, final String key,
			final Component tooltip, final boolean value, final Consumer<Boolean> change) {
			super(x, y, width, 20, TextComponent.EMPTY, ignored -> {},
				(ignored, graphics, mouseX, mouseY) -> renderTooltip(graphics, tooltip, mouseX, mouseY));
			this.key = key;
			this.value = value;
			this.change = change;
			updateLabel();
		}

		@Override
		public void onPress() {
			if (!this.active) return;
			this.value = !this.value;
			this.change.accept(this.value);
			updateLabel();
		}

		private void updateLabel() {
			this.setMessage(CommonComponents.optionStatus(text("option." + this.key), this.value));
		}
	}
}
