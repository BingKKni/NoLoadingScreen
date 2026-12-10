package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** 1.21.1 LevelLoadStatusManager readiness and chunk lookup helpers. */
public final class LevelAccess {
	private LevelAccess() {}

	public static void release(final LevelLoadStatusManager manager) {
		// LevelLoadStatusManagerMixin advances vanilla's state machine during manager.tick().
	}

	public static boolean hasChunk(final ClientLevel level, final ChunkPos pos) {
		return level.getChunkSource().hasChunk(pos.x, pos.z);
	}

	public static boolean hasChunk(final ClientLevel level, final Vec3 pos) {
		return hasChunk(level, new ChunkPos(BlockPos.containing(pos)));
	}
}
