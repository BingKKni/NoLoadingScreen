package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.phys.Vec3;

/** 1.21.1 区块加载查询、实体世界与物品放置权限适配。 */
public final class LevelAccess {
	private LevelAccess() {}

	public static void release(final LevelLoadStatusManager manager) {
		// 1.21.1 由 LevelLoadStatusManagerMixin 在 manager.tick() 中放行状态机
	}

	public static Level entityLevel(final Entity entity) {
		return entity.level();
	}

	public static void addLocalEntity(final ClientLevel level, final Entity entity) {
		level.addEntity(entity);
	}

	public static boolean isOnGround(final Entity entity) {
		return entity.onGround();
	}

	public static boolean canPlaceInAdventureMode(final ClientLevel level, final ItemStack stack, final BlockPos pos) {
		return stack.has(net.minecraft.core.component.DataComponents.CAN_PLACE_ON)
			&& stack.get(net.minecraft.core.component.DataComponents.CAN_PLACE_ON).test(
				new BlockInWorld(level, pos, false)
			);
	}

	public static boolean isItemEnabled(final ClientLevel level, final ItemStack stack) {
		return stack.isItemEnabled(level.enabledFeatures());
	}

	public static boolean hasChunk(final ClientLevel level, final ChunkPos pos) {
		return level.getChunkSource().hasChunk(pos.x, pos.z);
	}

	public static boolean hasChunk(final ClientLevel level, final int chunkX, final int chunkZ) {
		return level.getChunkSource().hasChunk(chunkX, chunkZ);
	}

	public static boolean hasChunk(final ClientLevel level, final Vec3 pos) {
		return level.getChunkSource().hasChunk(((int) Math.floor(pos.x)) >> 4, ((int) Math.floor(pos.z)) >> 4);
	}

	public static boolean hasChunk(final ClientLevel level, final BlockPos pos) {
		return level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
	}
}
