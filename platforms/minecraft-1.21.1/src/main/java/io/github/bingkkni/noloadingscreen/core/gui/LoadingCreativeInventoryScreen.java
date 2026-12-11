package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;

/** Vanilla 1.21.1 creative catalog/search/tabs with a disposable inventory and guarded packet exits. */
public final class LoadingCreativeInventoryScreen extends CreativeModeInventoryScreen {
	private final LocalPlayer player;

	public LoadingCreativeInventoryScreen(final LocalPlayer player) {
		super(player, player.level().enabledFeatures(), false);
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
	public boolean mouseClicked(final double mouseX, final double mouseY, final int button) {
		return bound(() -> super.mouseClicked(mouseX, mouseY, button));
	}

	@Override
	public boolean mouseReleased(final double mouseX, final double mouseY, final int button) {
		return bound(() -> super.mouseReleased(mouseX, mouseY, button));
	}

	@Override
	public boolean mouseDragged(
		final double mouseX, final double mouseY, final int button, final double dragX, final double dragY
	) {
		return bound(() -> super.mouseDragged(mouseX, mouseY, button, dragX, dragY));
	}

	@Override
	public boolean mouseScrolled(final double mouseX, final double mouseY, final double scrollX, final double scrollY) {
		return bound(() -> super.mouseScrolled(mouseX, mouseY, scrollX, scrollY));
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
