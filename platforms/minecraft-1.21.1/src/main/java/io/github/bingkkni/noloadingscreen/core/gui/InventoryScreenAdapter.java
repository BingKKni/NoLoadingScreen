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

/** 1.21.1 immediate-mode inventory drawing and vanilla click conversion. */
abstract class InventoryScreenAdapter extends AbstractContainerScreen<InventoryMenu> {
	protected final LocalPlayer player;

	protected InventoryScreenAdapter(final LocalPlayer player) {
		super(player.inventoryMenu, player.getInventory(), Component.translatable("container.inventory"));
		this.player = player;
	}

	@Override
	public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		this.renderTooltip(graphics, mouseX, mouseY);
	}

	@Override
	protected void renderBg(final GuiGraphics graphics, final float partialTick, final int mouseX, final int mouseY) {
		graphics.blit(INVENTORY_LOCATION, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight);
		InventoryScreen.renderEntityInInventoryFollowsMouse(
			graphics,
			this.leftPos + 26,
			this.topPos + 8,
			this.leftPos + 75,
			this.topPos + 78,
			30,
			0.0625F,
			mouseX,
			mouseY,
			this.player
		);
	}

	@Override
	protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
		graphics.drawString(this.font, Component.translatable("container.crafting"), 97, 6, 0x404040, false);
	}

	@Override
	protected void slotClicked(final Slot slot, final int slotId, final int button, final ClickType input) {
		PlaceholderInteraction.clickSlot(
			this.player,
			slot != null ? slot.index : slotId,
			button,
			InventoryClick.valueOf(input.name())
		);
	}
}
