package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.InventoryClick;
import io.github.bingkkni.noloadingscreen.core.PlaceholderInteraction;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;

/** Inventory drawing and click conversion for Minecraft 1.18.2 - 1.19.2. */
abstract class InventoryScreenAdapter extends AbstractContainerScreen<InventoryMenu> {
	protected final LocalPlayer player;

	protected InventoryScreenAdapter(final LocalPlayer player) {
		super(player.inventoryMenu, player.getInventory(), ClientUi.translatable("container.inventory"));
		this.player = player;
	}

	@Override
	public void render(final PoseStack poseStack, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(poseStack);
		super.render(poseStack, mouseX, mouseY, partialTick);
		this.renderTooltip(poseStack, mouseX, mouseY);
	}

	@Override
	protected void renderBg(final PoseStack poseStack, final float partialTick, final int mouseX, final int mouseY) {
		RenderSystem.setShader(GameRenderer::getPositionTexShader);
		RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
		RenderSystem.setShaderTexture(0, INVENTORY_LOCATION);
		this.blit(poseStack, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight);
		InventoryScreen.renderEntityInInventory(
			this.leftPos + 51,
			this.topPos + 75,
			30,
			(float) (this.leftPos + 51) - mouseX,
			(float) (this.topPos + 75 - 50) - mouseY,
			this.player
		);
	}

	@Override
	protected void renderLabels(final PoseStack poseStack, final int mouseX, final int mouseY) {
		this.font.draw(poseStack, ClientUi.translatable("container.crafting"), 97.0F, 8.0F, 0x404040);
	}

	@Override
	protected void slotClicked(final Slot slot, final int slotId, final int button, final ClickType clickType) {
		PlaceholderInteraction.clickSlot(
			this.player,
			slot != null ? slot.index : slotId,
			button,
			InventoryClick.valueOf(clickType.name())
		);
	}
}
