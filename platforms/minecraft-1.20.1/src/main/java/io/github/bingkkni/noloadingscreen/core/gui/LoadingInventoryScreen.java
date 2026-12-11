package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Vanilla inventory presentation and local manipulation without a server container lifecycle (1.18.2 - 1.20.1). */
public final class LoadingInventoryScreen extends InventoryScreenAdapter {
	public LoadingInventoryScreen(final LocalPlayer player) {
		super(player);
	}

	@Override
	public void resize(final Minecraft minecraft, final int width, final int height) {
		this.withPlayer(() -> {
			super.resize(minecraft, width, height);
			return true;
		});
	}

	@Override
	public boolean mouseClicked(final double mouseX, final double mouseY, final int button) {
		return this.withPlayer(() -> super.mouseClicked(mouseX, mouseY, button));
	}

	@Override
	public boolean mouseReleased(final double mouseX, final double mouseY, final int button) {
		return this.withPlayer(() -> super.mouseReleased(mouseX, mouseY, button));
	}

	@Override
	public boolean mouseDragged(final double mouseX, final double mouseY, final int button, final double dx, final double dy) {
		return this.withPlayer(() -> super.mouseDragged(mouseX, mouseY, button, dx, dy));
	}

	@Override
	public boolean keyPressed(final int keyCode, final int scanCode, final int modifiers) {
		return this.withPlayer(() -> super.keyPressed(keyCode, scanCode, modifiers));
	}

	private boolean withPlayer(final BooleanSupplier action) {
		if (!PlaceholderWorld.bind()) return false;
		try {
			return PlaceholderWorld.owns(this.player) && action.getAsBoolean();
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	@Override
	public void onClose() {
		ClientUi.setScreen(this.minecraft, null);
	}

	@Override
	public void removed() {}
}
