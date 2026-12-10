package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.vector.Vector3d;

/** Chunk residency checks on Minecraft 1.16.5 without treating EmptyChunk fallbacks as loaded terrain. */
public final class LevelAccess {
	private LevelAccess() {}

	public static boolean hasChunk(final ClientWorld level, final int chunkX, final int chunkZ) {
		return level != null && level.getChunkSource().hasChunk(chunkX, chunkZ);
	}

	public static boolean hasChunk(final ClientWorld level, final ChunkPos chunkPos) {
		return chunkPos != null && hasChunk(level, chunkPos.x, chunkPos.z);
	}

	public static boolean hasChunk(final ClientWorld level, final Vector3d pos) {
		return pos != null && hasChunk(level, MathHelper.floor(pos.x) >> 4, MathHelper.floor(pos.z) >> 4);
	}
}
