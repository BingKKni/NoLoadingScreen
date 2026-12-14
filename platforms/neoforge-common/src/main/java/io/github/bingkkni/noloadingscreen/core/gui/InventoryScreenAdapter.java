package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.PlaceholderInteraction;
import io.github.bingkkni.noloadingscreen.core.InventoryClick;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;

/** 占位背包界面渲染与点击类型转换适配器。 */
abstract class InventoryScreenAdapter extends AbstractContainerScreen<InventoryMenu> {
	protected final LocalPlayer player;
	protected InventoryScreenAdapter(LocalPlayer player) {
		super(player.inventoryMenu, player.getInventory(), Component.translatable("container.inventory"));
		this.player = player;
	}
	@Override
	public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		// 旧版容器界面需由具体子类自行渲染物品提示框
		this.renderTooltip(graphics, mouseX, mouseY);
	}

	@Override
	protected void renderBg(final GuiGraphics graphics, final float partialTick, final int mouseX, final int mouseY) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, INVENTORY_LOCATION, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight, 256, 256);
		InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, this.leftPos + 26, this.topPos + 8,
			this.leftPos + 75, this.topPos + 78, 30, .0625F, mouseX, mouseY, this.player);
	}

	@Override
	protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
		// 保持原版合成标签，不显示额外提示文案
		graphics.drawString(this.font, Component.translatable("container.crafting"), 97, 6, 0xFF404040, false);
	}

	@Override
	protected void slotClicked(final Slot slot, final int slotId, final int button, final ClickType input) {
		PlaceholderInteraction.clickSlot(this.player, slot != null ? slot.index : slotId, button, InventoryClick.valueOf(input.name()));
	}

}
