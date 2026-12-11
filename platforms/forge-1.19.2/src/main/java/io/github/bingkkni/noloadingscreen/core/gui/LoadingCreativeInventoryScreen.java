package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;

/** Vanilla creative catalog/search/tabs with a disposable inventory and guarded packet exits (1.18.2 - 1.19.2). */
public final class LoadingCreativeInventoryScreen extends CreativeModeInventoryScreen {
	private final LocalPlayer player;

	public LoadingCreativeInventoryScreen(final LocalPlayer player) {
		super(player);
		this.player = player;
	}

	private boolean bound(final BooleanSupplier action) {
		if (!PlaceholderWorld.bind()) return false;
		try {
			return PlaceholderWorld.owns(this.player) && action.getAsBoolean();
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	@Override
	protected void init() {
		bound(() -> {
			super.init();
			return true;
		});
	}

	@Override
	public void resize(final Minecraft minecraft, final int width, final int height) {
		bound(() -> {
			super.resize(minecraft, width, height);
			return true;
		});
	}

	@Override
	public void containerTick() {
		bound(() -> {
			super.containerTick();
			return true;
		});
	}

	@Override
	public void render(final PoseStack poseStack, final int mouseX, final int mouseY, final float partialTick) {
		bound(() -> {
			super.render(poseStack, mouseX, mouseY, partialTick);
			return true;
		});
	}

	@Override
	public boolean mouseClicked(final double x, final double y, final int button) {
		return bound(() -> super.mouseClicked(x, y, button));
	}

	@Override
	public boolean mouseReleased(final double x, final double y, final int button) {
		return bound(() -> super.mouseReleased(x, y, button));
	}

	@Override
	public boolean mouseDragged(final double x, final double y, final int button, final double dx, final double dy) {
		return bound(() -> super.mouseDragged(x, y, button, dx, dy));
	}

	@Override
	public boolean mouseScrolled(final double x, final double y, final double delta) {
		return bound(() -> super.mouseScrolled(x, y, delta));
	}

	@Override
	public boolean keyPressed(final int keyCode, final int scanCode, final int modifiers) {
		return bound(() -> super.keyPressed(keyCode, scanCode, modifiers));
	}

	@Override
	public boolean charTyped(final char codePoint, final int modifiers) {
		return bound(() -> super.charTyped(codePoint, modifiers));
	}

	@Override
	public void onClose() {
		ClientUi.setScreen(this.minecraft, null);
	}

	@Override
	public void removed() {
		bound(() -> {
			super.removed();
			this.player.containerMenu = this.player.inventoryMenu;
			return true;
		});
	}
}
