package io.github.bingkkni.noloadingscreen.core.gui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 1.20.1 设置页底层渲染与按钮构造适配。 */
abstract class OptionsScreenBase extends Screen {
	protected final Map<Integer, Component> headers = new LinkedHashMap<>();

	protected OptionsScreenBase(final String titleKey) {
		super(optionText(titleKey));
	}

	protected static Component optionText(final String key) {
		return Component.translatable("noloadingscreen." + key);
	}

	protected final void addActionButton(final int x, final int y, final int width, final Component label,
		final Component tooltip, final Runnable action) {
		Button.Builder builder = Button.builder(label, ignored -> action.run()).bounds(x, y, width, 20);
		if (tooltip != null) builder.tooltip(Tooltip.create(tooltip));
		this.addRenderableWidget(builder.build());
	}

	protected final void addToggleButton(final int x, final int y, final int width, final String key,
		final boolean value, final boolean active, final Consumer<Boolean> change) {
		Component tooltip = optionText("option." + key + ".tooltip");
		CycleButton<Boolean> widget = CycleButton.onOffBuilder(value)
			.withTooltip(ignored -> Tooltip.create(tooltip))
			.create(x, y, width, 20, optionText("option." + key), (button, selected) -> change.accept(selected));
		widget.active = active;
		this.addRenderableWidget(widget);
	}

	@Override
	public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(graphics);
		graphics.drawCenteredString(this.font, this.title, this.width / 2, 15, 0xFFFFFFFF);
		this.headers.forEach((y, label) -> graphics.drawCenteredString(this.font, label, this.width / 2, y, 0xFFFFFFFF));
		super.render(graphics, mouseX, mouseY, partialTick);
	}
}
