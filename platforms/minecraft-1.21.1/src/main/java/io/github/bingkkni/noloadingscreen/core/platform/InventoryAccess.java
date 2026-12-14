package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.InventoryClick;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ClickType;

/** 1.21.1 原版容器槽位点击类型桥接。 */
public final class InventoryAccess {
	private InventoryAccess() {}

	public static void click(final LocalPlayer player, final int slot, final int button, final InventoryClick input) {
		player.inventoryMenu.clicked(slot, button, ClickType.valueOf(input.name()), player);
	}
}
