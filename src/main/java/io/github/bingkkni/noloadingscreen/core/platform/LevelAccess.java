package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;

/** 26.2+ 区块就绪、实体归属与本地实体挂载适配。 */
public final class LevelAccess {
	private LevelAccess() {}
	public static Level entityLevel(final Entity entity) { return entity.level(); }
	public static void addLocalEntity(final ClientLevel level, final Entity entity) { level.addEntity(entity); }
	public static void release(LevelLoadTracker tracker) {
		Runnable callback = tracker.getPlayerCompiledSectionCallback();
		if (callback != null) {
			callback.run();
			NoLoadingScreen.onGateReleased();
		}
	}
	public static boolean hasChunk(ClientLevel level, int chunkX, int chunkZ) { return level.getChunkSource().hasChunk(chunkX, chunkZ); }
	public static boolean hasChunk(ClientLevel level, ChunkPos pos) { return level.getChunkSource().hasChunk(pos.x(), pos.z()); }
	public static boolean hasChunk(ClientLevel level, Vec3 pos) { return hasChunk(level, ChunkPos.containing(BlockPos.containing(pos))); }
}
