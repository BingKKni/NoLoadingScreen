package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.gui.screen.inventory.CreativeScreen;

/** Local-only creative inventory screen during placeholder scenes without emitting network packets. */
public final class LoadingCreativeInventoryScreen extends CreativeScreen {
	private final ClientPlayerEntity owner;

	public LoadingCreativeInventoryScreen(final ClientPlayerEntity player) {
		super(player);
		this.owner = player;
	}

	private boolean bound(final BooleanSupplier action) {
		if (!PlaceholderWorld.bind()) return false;
		try {
			return PlaceholderWorld.owns(this.owner) && action.getAsBoolean();
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	@Override
	protected void init() {
		bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				LoadingCreativeInventoryScreen.super.init();
				return true;
			}
		});
	}

	@Override
	public void resize(final Minecraft minecraft, final int width, final int height) {
		bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				LoadingCreativeInventoryScreen.super.resize(minecraft, width, height);
				return true;
			}
		});
	}

	@Override
	public void tick() {
		bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				LoadingCreativeInventoryScreen.super.tick();
				return true;
			}
		});
	}

	@Override
	public boolean mouseClicked(final double mouseX, final double mouseY, final int button) {
		return bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingCreativeInventoryScreen.super.mouseClicked(mouseX, mouseY, button);
			}
		});
	}

	@Override
	public boolean mouseReleased(final double mouseX, final double mouseY, final int button) {
		return bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingCreativeInventoryScreen.super.mouseReleased(mouseX, mouseY, button);
			}
		});
	}

	@Override
	public boolean mouseDragged(
		final double mouseX, final double mouseY, final int button, final double dx, final double dy
	) {
		return bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingCreativeInventoryScreen.super.mouseDragged(mouseX, mouseY, button, dx, dy);
			}
		});
	}

	@Override
	public boolean mouseScrolled(final double mouseX, final double mouseY, final double delta) {
		return bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingCreativeInventoryScreen.super.mouseScrolled(mouseX, mouseY, delta);
			}
		});
	}

	@Override
	public boolean keyPressed(final int keyCode, final int scanCode, final int modifiers) {
		return bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingCreativeInventoryScreen.super.keyPressed(keyCode, scanCode, modifiers);
			}
		});
	}

	@Override
	public boolean charTyped(final char codePoint, final int modifiers) {
		return bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				return LoadingCreativeInventoryScreen.super.charTyped(codePoint, modifiers);
			}
		});
	}

	@Override
	public void onClose() {
		ClientUi.setScreen(this.minecraft, null);
	}

	@Override
	public void removed() {
		bound(new BooleanSupplier() {
			@Override
			public boolean getAsBoolean() {
				LoadingCreativeInventoryScreen.super.removed();
				LoadingCreativeInventoryScreen.this.owner.containerMenu = LoadingCreativeInventoryScreen.this.owner.inventoryMenu;
				return true;
			}
		});
	}
}
