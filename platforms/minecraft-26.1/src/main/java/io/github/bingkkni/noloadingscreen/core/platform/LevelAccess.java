package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** 26.1 区块就绪与本地实体适配（由 WaitingForPlayerChunkMixin 放行门控）。 */
public final class LevelAccess {
	private LevelAccess() {}
	public static Level entityLevel(final Entity entity) { return entity.level(); }
	public static void addLocalEntity(final ClientLevel level, final Entity entity) { level.addEntity(entity); }
	public static void release(LevelLoadTracker tracker) {
		// 26.1 由 WaitingForPlayerChunkMixin 在下一原版 tick 放行门控
	}
	public static boolean hasChunk(ClientLevel level, int chunkX, int chunkZ) { return level.getChunkSource().hasChunk(chunkX, chunkZ); }
	public static boolean hasChunk(ClientLevel level, ChunkPos pos) { return level.getChunkSource().hasChunk(pos.x(), pos.z()); }
	public static boolean hasChunk(ClientLevel level, Vec3 pos) { return hasChunk(level, ChunkPos.containing(BlockPos.containing(pos))); }
}
