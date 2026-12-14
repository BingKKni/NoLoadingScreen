package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** 1.18.2–1.19.2 设置页底层渲染与按钮构造适配。 */
abstract class OptionsScreenBase extends Screen {
	protected final Map<Integer, Component> headers = new LinkedHashMap<>();

	protected OptionsScreenBase(final String titleKey) {
		super(optionText(titleKey));
	}

	protected static Component optionText(final String key) {
		return ClientUi.translatable("noloadingscreen." + key);
	}

	protected final void addActionButton(final int x, final int y, final int width, final Component label,
		final Component tooltip, final Runnable action) {
		this.addRenderableWidget(new Button(x, y, width, 20, label, ignored -> action.run(),
			(ignored, graphics, mouseX, mouseY) -> {
				if (tooltip != null) renderTooltip(graphics, tooltip, mouseX, mouseY);
			}));
	}

	protected final void addToggleButton(final int x, final int y, final int width, final String key,
		final boolean value, final boolean active, final Consumer<Boolean> change) {
		BooleanToggle widget = new BooleanToggle(x, y, width, key, optionText("option." + key + ".tooltip"), value, change);
		widget.active = active;
		this.addRenderableWidget(widget);
	}

	@Override
	public void render(final PoseStack graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(graphics);
		drawCenteredString(graphics, this.font, this.title, this.width / 2, 15, 0xFFFFFFFF);
		this.headers.forEach((y, label) -> drawCenteredString(graphics, this.font, label, this.width / 2, y, 0xFFFFFFFF));
		super.render(graphics, mouseX, mouseY, partialTick);
	}

	private final class BooleanToggle extends Button {
		private final String key;
		private final Consumer<Boolean> change;
		private boolean value;

		private BooleanToggle(final int x, final int y, final int width, final String key,
			final Component tooltip, final boolean value, final Consumer<Boolean> change) {
			super(x, y, width, 20, ClientUi.literal(""), ignored -> {},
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
			this.setMessage(CommonComponents.optionStatus(optionText("option." + this.key), this.value));
		}
	}
}
