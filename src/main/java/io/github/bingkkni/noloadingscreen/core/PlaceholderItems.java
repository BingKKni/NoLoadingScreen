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

/** 占位世界中的本地掉落物物理模拟与拾取处理。 */
public final class PlaceholderItems {
	private static final Map<ItemEntity, Integer> items = new IdentityHashMap<>();
	private static int nextId = -1;

	private PlaceholderItems() {}

	public static boolean owns(final Entity entity) {
		return items.containsKey(entity);
	}

	// 清理全部本地掉落物并确保集合置空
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

	// 分配负实体 ID 生成本地掉落物并挂载到占位世界
	public static void drop(final LocalPlayer player, final ItemStack stack) {
		if (!PlaceholderWorld.owns(player) || stack.isEmpty()) return;
		ClientLevel level = (ClientLevel) LevelAccess.entityLevel(player);
		ItemEntity item = new ItemEntity(level, player.getX(), player.getEyeY() - 0.3, player.getZ(), stack.copy());
		while (level.getEntity(nextId) != null) nextId--;
		item.setId(nextId--);
		item.setDeltaMovement(player.getLookAngle().scale(0.3).add(0.0, 0.1, 0.0));
		item.setOldPosAndRot();
		LevelAccess.addLocalEntity(level, item);
		items.put(item, 40);
		PlayerAnimation.swingAttack(player);
	}

	// 每刻推进本地掉落物重力碰撞与玩家近距拾取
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
			entry.setValue(Math.max(0, entry.getValue() - 1));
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
		for (ItemEntity item : LevelAccess.entityLevel(player).getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(1.0, 0.5, 1.0))) {
			ItemEntityAccessor pickup = (ItemEntityAccessor) item;
			int delay = pickup.nls$pickupDelay();
			if (!owns(item) && delay > 0 && delay < 32767) pickup.nls$pickupDelay(delay - 1);
			if (item.isRemoved() || items.getOrDefault(item, 0) > 0 || item.hasPickUpDelay()) continue;
			ItemStack existing = item.getItem();
			int before = existing.getCount();
			ItemStack stack = existing.copy();
			player.getInventory().add(stack);
			if (stack.getCount() < before) {
				PlaceholderBlockEffects.pickup(item, player);
				if (stack.isEmpty()) item.discard();
				else item.setItem(stack);
			}
		}
	}
}
