package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.network.chat.Component;

/** Drawing adapter for the loading overlay on Minecraft 1.18.2 - 1.19.2. */
public record LoadingCanvas(PoseStack poseStack) {
	public int guiWidth() {
		return Minecraft.getInstance().getWindow().getGuiScaledWidth();
	}

	public int guiHeight() {
		return Minecraft.getInstance().getWindow().getGuiScaledHeight();
	}

	public void centeredText(final Font font, final Component text, final int x, final int y, final int color) {
		GuiComponent.drawCenteredString(poseStack, font, text, x, y, color);
	}

	public void fill(final int left, final int top, final int right, final int bottom, final int color) {
		GuiComponent.fill(poseStack, left, top, right, bottom, color);
	}
}
