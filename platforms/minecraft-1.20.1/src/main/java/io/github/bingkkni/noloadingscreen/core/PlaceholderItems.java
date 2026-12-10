package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.ItemEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.PlayerAnimation;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Client-local dropped item entities inside the disposable placeholder world (1.18.2 - 1.20.1). */
public final class PlaceholderItems {
	private static final Map<ItemEntity, Integer> items = new IdentityHashMap<>();
	private static int nextId = -1;

	private PlaceholderItems() {}

	public static boolean owns(final Entity entity) {
		return items.containsKey(entity);
	}

	public static void clear() {
		try {
			for (ItemEntity item : items.keySet()) item.discard();
		} finally {
			items.clear();
		}
	}

	public static void clear(final CleanupTasks cleanup) {
		try {
			for (ItemEntity item : items.keySet()) cleanup.run(item::discard);
		} finally {
			items.clear();
		}
	}

	public static void dropSelected(final LocalPlayer player, final boolean wholeStack) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator()) return;
		ItemStack held = player.getMainHandItem();
		if (!held.isEmpty()) drop(player, held.split(wholeStack ? held.getCount() : 1));
	}

	public static void drop(final LocalPlayer player, final ItemStack stack) {
		if (!PlaceholderWorld.owns(player) || stack.isEmpty()) return;
		ClientLevel level = (ClientLevel) LevelAccess.entityLevel(player);
		ItemEntity item = new ItemEntity(level, player.getX(), player.getEyeY() - 0.3, player.getZ(), stack.copy());
		while (level.getEntity(nextId) != null) nextId--;
		int entityId = nextId--;
		item.setId(entityId);
		item.setDeltaMovement(player.getLookAngle().scale(0.3).add(0.0, 0.1, 0.0));
		item.setOldPosAndRot();
		level.putNonPlayerEntity(entityId, item);
		items.put(item, Integer.valueOf(40));
		PlayerAnimation.swingAttack(player);
	}

	public static void tick(final LocalPlayer player) {
		if (!PlaceholderWorld.owns(player)) return;
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (stack.getPopTime() > 0) stack.setPopTime(stack.getPopTime() - 1);
		}
		var iterator = items.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			ItemEntity item = entry.getKey();
			if (item.isRemoved() || item.getItem().isEmpty()) {
				iterator.remove();
				continue;
			}
			ItemEntityAccessor animation = (ItemEntityAccessor) item;
			if (animation.nls$age() >= 6000) {
				item.discard();
				iterator.remove();
				continue;
			}
			entry.setValue(Integer.valueOf(Math.max(0, entry.getValue().intValue() - 1)));
			item.setOldPosAndRot();
			Vec3 requested = item.getDeltaMovement().add(0.0, -0.04, 0.0);
			Vec3 resolved = ((EntityAccessor) item).nls$collide(requested);
			item.setPos(item.position().add(resolved));
			boolean ground = requested.y < 0.0 && Math.abs(requested.y - resolved.y) > 1.0E-7;
			item.setOnGround(ground);
			item.setDeltaMovement(new Vec3(
				Math.abs(requested.x - resolved.x) > 1.0E-7 ? 0.0 : requested.x * (ground ? 0.58 : 0.98),
				ground ? 0.0 : requested.y * 0.98,
				Math.abs(requested.z - resolved.z) > 1.0E-7 ? 0.0 : requested.z * (ground ? 0.58 : 0.98)
			));
			item.tickCount++;
			animation.nls$age(animation.nls$age() + 1);
		}
		if (player.isSpectator()) return;
		LevelAccess.entityLevel(player).getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(1.0, 0.5, 1.0)).forEach(item -> {
			ItemEntityAccessor pickup = (ItemEntityAccessor) item;
			int delay = pickup.nls$pickupDelay();
			if (!owns(item) && delay > 0 && delay < 32767) pickup.nls$pickupDelay(delay - 1);
			if (item.isRemoved() || items.getOrDefault(item, Integer.valueOf(0)).intValue() > 0 || item.hasPickUpDelay()) return;
			ItemStack existing = item.getItem();
			int before = existing.getCount();
			ItemStack stack = existing.copy();
			player.getInventory().add(stack);
			if (stack.getCount() < before) {
				PlaceholderBlockEffects.pickup(item, player);
				if (stack.isEmpty()) item.discard();
				else item.setItem(stack);
			}
		});
	}
}
