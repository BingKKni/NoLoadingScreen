package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform.DecodedChunk;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform.SpawnTarget;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform.WorldEnvironment;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform.WorldStemSettings;

/** 单次新建世界预览会话，由服务端线程发布出生点并采集区块快照。 */
final class NewWorldPreview {
	static final int NEW_WORLD_PREVIEW_RADIUS = 3;

	@FunctionalInterface
	interface Snapshotter {
		DecodedChunk snapshot(int x, int z);
	}

	final int sessionId;
	final Object worldData;
	final WorldStemSettings settings;
	private final int radius;
	private long[] pending;
	private int pendingCount;
	private boolean spawnCaptured;
	private volatile boolean observing = true;
	private volatile SpawnTarget spawn;
	private WorldEnvironment environment;

	NewWorldPreview(final int sessionId, final Object worldData, final WorldStemSettings settings, final int preloadRadius) {
		this.sessionId = sessionId;
		this.worldData = worldData;
		this.settings = settings;
		this.radius = Math.min(NEW_WORLD_PREVIEW_RADIUS, preloadRadius);
	}

	boolean isObserving() {
		return observing;
	}

	void stopObserving() {
		observing = false;
	}

	SpawnTarget spawn() {
		return spawn;
	}

	WorldEnvironment environment() {
		return environment;
	}

	// 发布不可移动的出生点预览目标与待扫螺旋区块表
	boolean publish(final SpawnTarget spawn, final WorldEnvironment environment) {
		if (!observing || this.spawn != null || spawn.movementAllowed() || spawn.mayFly() || spawn.flying()) return false;
		this.pending = AnvilRegionReader.spiralChunks(spawn.chunkX(), spawn.chunkZ(), radius);
		this.pendingCount = pending.length;
		this.environment = environment;
		this.spawn = spawn;
		return true;
	}

	// 扫描已生成完成的区块快照并按会话入队
	void capture(final Snapshotter snapshotter) {
		SpawnTarget target = spawn;
		if (target == null || !observing) return;
		int first = 0;
		if (!spawnCaptured) {
			// 优先确保出生点区块最先入队，再采集周边邻块
			DecodedChunk chunk = snapshotter.snapshot(target.chunkX(), target.chunkZ());
			if (chunk == null) return;
			WorldPreload.enqueueGeneratedChunk(sessionId, chunk);
			spawnCaptured = true;
			first = 1;
		}
		int remaining = 0;
		for (int i = first; i < pendingCount && observing; i++) {
			long key = pending[i];
			DecodedChunk chunk = snapshotter.snapshot(AnvilRegionReader.unpackX(key), AnvilRegionReader.unpackZ(key));
			if (chunk == null) {
				pending[remaining++] = key;
			} else {
				WorldPreload.enqueueGeneratedChunk(sessionId, chunk);
			}
		}
		pendingCount = remaining;
		if (pendingCount == 0) stopObserving();
	}
}
