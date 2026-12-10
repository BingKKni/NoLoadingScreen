package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.phys.Vec3;

/** Chunk readiness and entity level/ground access for Minecraft 1.18.2 - 1.19.2. */
public final class LevelAccess {
	private LevelAccess() {}

	public static Level entityLevel(final Entity entity) {
		return entity.level;
	}

	public static boolean isOnGround(final Entity entity) {
		return entity.isOnGround();
	}

	public static boolean canPlaceInAdventureMode(final ClientLevel level, final ItemStack stack, final BlockPos pos) {
		return stack.hasAdventureModePlaceTagForBlock(
			level.registryAccess().registryOrThrow(Registry.BLOCK_REGISTRY),
			new BlockInWorld(level, pos, false)
		);
	}

	public static boolean isItemEnabled(final ClientLevel level, final ItemStack stack) {
		return true;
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
