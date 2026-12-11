package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.gui.screen.inventory.InventoryScreen;

/** Local-only survival inventory screen during placeholder scenes without emitting container close packets. */
public final class LoadingInventoryScreen extends InventoryScreen {
	private final ClientPlayerEntity owner;

	public LoadingInventoryScreen(final ClientPlayerEntity player) {
		super(player);
		this.owner = player;
	}

	private boolean withPlayer(final BooleanSupplier action) {
		if (!PlaceholderWorld.bind()) return false;
		try {
			return PlaceholderWorld.owns(this.owner) && action.getAsBoolean();
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	@Override
	public void resize(final Minecraft minecraft, final int width, final int height) {
		this.withPlayer(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				LoadingInventoryScreen.super.resize(minecraft, width, height);
				return true;
			}
		});
	}

	@Override
	public void tick() {
		this.withPlayer(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				LoadingInventoryScreen.super.tick();
				return true;
			}
		});
	}

	@Override
	public boolean mouseClicked(final double mouseX, final double mouseY, final int button) {
		return this.withPlayer(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingInventoryScreen.super.mouseClicked(mouseX, mouseY, button);
			}
		});
	}

	@Override
	public boolean mouseReleased(final double mouseX, final double mouseY, final int button) {
		return this.withPlayer(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingInventoryScreen.super.mouseReleased(mouseX, mouseY, button);
			}
		});
	}

	@Override
	public boolean mouseDragged(
		final double mouseX, final double mouseY, final int button, final double dx, final double dy
	) {
		return this.withPlayer(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingInventoryScreen.super.mouseDragged(mouseX, mouseY, button, dx, dy);
			}
		});
	}

	@Override
	public boolean keyPressed(final int keyCode, final int scanCode, final int modifiers) {
		return this.withPlayer(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingInventoryScreen.super.keyPressed(keyCode, scanCode, modifiers);
			}
		});
	}

	@Override
	public void onClose() {
		ClientUi.setScreen(this.minecraft, null);
	}

	@Override
	public void removed() {}
}
