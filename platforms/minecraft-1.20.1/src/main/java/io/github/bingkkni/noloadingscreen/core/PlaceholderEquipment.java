package io.github.bingkkni.noloadingscreen.core;

import java.util.EnumMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Reconciles changed local equipment attributes without invoking server callbacks (1.18.2 - 1.20.1). */
public final class PlaceholderEquipment {
	private static final EquipmentSlot[] SLOTS = EquipmentSlot.values();
	private static final EnumMap<EquipmentSlot, ItemStack> previous = new EnumMap<>(EquipmentSlot.class);

	private PlaceholderEquipment() {}

	public static void clear() {
		previous.clear();
	}

	public static void reset(final LocalPlayer player) {
		clear();
		for (EquipmentSlot slot : SLOTS) previous.put(slot, player.getItemBySlot(slot).copy());
	}

	public static void update(final LocalPlayer player) {
		for (EquipmentSlot slot : SLOTS) {
			ItemStack current = player.getItemBySlot(slot);
			ItemStack old = previous.get(slot);
			if (old == null || ItemStack.matches(old, current)) continue;
			old.getAttributeModifiers(slot).forEach((attribute, modifier) -> {
				var instance = player.getAttribute(attribute);
				if (instance != null) instance.removeModifier(modifier);
			});
			current.getAttributeModifiers(slot).forEach((attribute, modifier) -> {
				var instance = player.getAttribute(attribute);
				if (instance != null) {
					instance.removeModifier(modifier.getId());
					instance.addTransientModifier(modifier);
				}
			});
			previous.put(slot, current.copy());
		}
	}
}
