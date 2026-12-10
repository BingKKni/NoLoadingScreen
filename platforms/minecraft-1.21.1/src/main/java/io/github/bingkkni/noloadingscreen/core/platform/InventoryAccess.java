package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.InventoryClick;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ClickType;

/** Vanilla 1.21.1 click type bridge. */
public final class InventoryAccess {
	private InventoryAccess() {}

	public static void click(final LocalPlayer player, final int slot, final int button, final InventoryClick input) {
		player.inventoryMenu.clicked(slot, button, ClickType.valueOf(input.name()), player);
	}
}
