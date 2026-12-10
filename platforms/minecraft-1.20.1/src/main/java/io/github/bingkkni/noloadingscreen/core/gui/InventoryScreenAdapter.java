package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.InventoryClick;
import io.github.bingkkni.noloadingscreen.core.PlaceholderInteraction;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;

/** Inventory drawing and click conversion for Minecraft 1.20.1. */
abstract class InventoryScreenAdapter extends AbstractContainerScreen<InventoryMenu> {
	protected final LocalPlayer player;

	protected InventoryScreenAdapter(final LocalPlayer player) {
		super(player.inventoryMenu, player.getInventory(), Component.translatable("container.inventory"));
		this.player = player;
	}

	@Override
	public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, partialTick);
		this.renderTooltip(graphics, mouseX, mouseY);
	}

	@Override
	protected void renderBg(final GuiGraphics graphics, final float partialTick, final int mouseX, final int mouseY) {
		graphics.blit(INVENTORY_LOCATION, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight);
		InventoryScreen.renderEntityInInventoryFollowsMouse(
			graphics,
			this.leftPos + 51,
			this.topPos + 75,
			30,
			(float) (this.leftPos + 51) - mouseX,
			(float) (this.topPos + 75 - 50) - mouseY,
			this.player
		);
	}

	@Override
	protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
		graphics.drawString(this.font, Component.translatable("container.crafting"), 97, 8, 0x404040, false);
	}

	@Override
	protected void slotClicked(final Slot slot, final int slotId, final int button, final ClickType clickType) {
		PlaceholderInteraction.clickSlot(this.player, slot != null ? slot.index : slotId, button, InventoryClick.valueOf(clickType.name()));
	}
}
