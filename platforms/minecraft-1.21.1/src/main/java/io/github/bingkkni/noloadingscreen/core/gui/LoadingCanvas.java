package io.github.bingkkni.noloadingscreen.core.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Immediate-mode 1.21.1 GUI drawing adapter. */
public record LoadingCanvas(GuiGraphics graphics) {
	public int guiWidth() {
		return graphics.guiWidth();
	}

	public int guiHeight() {
		return graphics.guiHeight();
	}

	public void centeredText(final Font font, final Component text, final int x, final int y, final int color) {
		graphics.drawCenteredString(font, text, x, y, color);
	}

	public void fill(final int left, final int top, final int right, final int bottom, final int color) {
		graphics.fill(left, top, right, bottom, color);
	}
}
