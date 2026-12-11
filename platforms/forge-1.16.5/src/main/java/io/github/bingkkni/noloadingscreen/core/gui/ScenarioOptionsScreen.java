package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.Consumer;
import com.mojang.blaze3d.matrix.MatrixStack;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraft.client.gui.DialogTexts;

abstract class ScenarioOptionsScreen extends Screen {
	private final Screen lastScreen;
	protected final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
	private final boolean submenu;
	private final java.util.Map<Integer, ITextComponent> headers = new java.util.LinkedHashMap<>();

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
		ITextComponent label = this.submenu ? text("options.back") : DialogTexts.GUI_DONE;
		ITextComponent tooltip = this.submenu ? text("options.back.tooltip") : null;
		this.addButton(button(this.width / 2 - backWidth / 2, this.height - 27, backWidth, label, tooltip, this::onClose));
	}

	protected abstract void addScenarioOptions();

	protected final void header(final String key, final int y) {
		this.headers.put(y, text("options.category." + key));
	}

	protected final void submenu(final String key, final int column, final int y, final Runnable open) {
		int buttonWidth = buttonWidth();
		this.addButton(button(columnX(column, buttonWidth), y, buttonWidth,
			text("option." + key), text("option." + key + ".tooltip"), open));
	}

	protected final void toggle(final String key, final int column, final int y, final boolean value,
		final boolean active, final Consumer<Boolean> change) {
		int buttonWidth = buttonWidth();
		int x = columnX(column, buttonWidth);
		ITextComponent tooltip = text("option." + key + ".tooltip");
		BooleanToggle widget = new BooleanToggle(this, x, y, buttonWidth, key, tooltip, value, change);
		widget.active = active;
		this.addButton(widget);
	}

	private int buttonWidth() {
		return Math.min(150, (this.width - 20) / 2);
	}

	private int columnX(final int column, final int buttonWidth) {
		return this.width / 2 + (column == 0 ? -buttonWidth - 5 : 5);
	}

	private Button button(final int x, final int y, final int width, final ITextComponent label,
		final ITextComponent tooltip, final Runnable action) {
		return new Button(x, y, width, 20, label, ignored -> action.run(),
			(ignored, graphics, mouseX, mouseY) -> {
				if (tooltip != null) renderTooltip(graphics, tooltip, mouseX, mouseY);
			});
	}

	@Override
	public void render(final MatrixStack graphics, final int mouseX, final int mouseY, final float partialTick) {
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

	private static ITextComponent text(final String key) {
		return new TranslationTextComponent("noloadingscreen." + key);
	}

	private static Button.ITooltip tooltipRenderer(
		final ScenarioOptionsScreen owner, final ITextComponent tooltip
	) {
		return new Button.ITooltip() {
			@Override
			public void onTooltip(
				final Button button, final MatrixStack graphics, final int mouseX, final int mouseY
			) {
				if (tooltip != null) owner.renderTooltip(graphics, tooltip, mouseX, mouseY);
			}
		};
	}

	private static final class BooleanToggle extends Button {
		private final String key;
		private final Consumer<Boolean> change;
		private boolean value;

		private BooleanToggle(final ScenarioOptionsScreen owner, final int x, final int y, final int width,
			final String key, final ITextComponent tooltip, final boolean value, final Consumer<Boolean> change) {
			super(x, y, width, 20, net.minecraft.util.text.StringTextComponent.EMPTY, ignored -> {},
				tooltipRenderer(owner, tooltip));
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
			this.setMessage(DialogTexts.optionStatus(text("option." + this.key), this.value));
		}
	}
}
