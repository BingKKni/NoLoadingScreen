package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.InventoryClick;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ContainerInput;

/** 26.1+ 背包点击类型桥接，白名单与归属校验在 PlaceholderInteraction。 */
public final class InventoryAccess {
	private InventoryAccess() {}
	public static void click(LocalPlayer player, int slot, int button, InventoryClick input) {
		player.inventoryMenu.clicked(slot, button, ContainerInput.valueOf(input.name()), player);
	}
}
