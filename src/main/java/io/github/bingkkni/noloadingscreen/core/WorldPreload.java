package io.github.bingkkni.noloadingscreen.core;

import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.CommonPlayerSpawnInfo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Two-phase singleplayer save preloading with in-place ClientLevel promotion on login. */
public final class WorldPreload {
	public static final int MAX_PRELOAD_RADIUS = 4;
	private static final int MAX_MOUNTS_PER_FRAME = 6;
	private static final long FRAME_BUDGET_NS = 4_000_000L;

	private static final AtomicInteger sessionCounter = new AtomicInteger();
	private static volatile int activeSessionId;
	private static volatile WorldPreloadPlatform.@Nullable SpawnTarget target;
	private static volatile WorldPreloadPlatform.@Nullable WorldStemSettings stemSettings;
	private static volatile WorldPreloadPlatform.@Nullable WorldEnvironment environment;
	private static volatile @Nullable CompletableFuture<Void> prefetchFuture;
	private static volatile boolean workerStarted;
	private static volatile int createdChunkRadius;

	private static volatile @Nullable ClientLevel promotingLevel;
	private static volatile boolean promotionPendingConsume;

	private static final ConcurrentHashMap<ChunkPos, WorldPreloadPlatform.RawChunk> prefetchedRaw =
		new ConcurrentHashMap<ChunkPos, WorldPreloadPlatform.RawChunk>();
	private static final ConcurrentLinkedQueue<WorldPreloadPlatform.DecodedChunk> readyQueue =
		new ConcurrentLinkedQueue<WorldPreloadPlatform.DecodedChunk>();
	private static final Map<Long, WorldPreloadPlatform.DecodedChunk> handoffCache =
		new HashMap<Long, WorldPreloadPlatform.DecodedChunk>();
	private static final Set<Long> preloadedChunks = new HashSet<Long>();
	private static final Set<Long> seededRealChunks = new HashSet<Long>();

	private static long startMs = -1L;
	private static long firstChunkMs = -1L;
	private static int mountedCount;
	private static boolean playerChunkMounted;
	private static boolean injectingPacket;

	private static final Object LOOK_LOCK = new Object();
	private static @Nullable LookSnapshot latestLook;
	private static volatile boolean lookFrozen;
	private static boolean lookClaimed;
	private static volatile @Nullable SyncedClientView syncedClientView;

	public record LookSnapshot(ResourceKey<Level> dimension, Vec3 originPos, float yRot, float xRot) {}

	public record SyncedClientView(Vec3 pos, float yRot, float xRot) {}

	private WorldPreload() {}

	public static boolean isInjectingPacket() {
		return injectingPacket;
	}

	public static void beginPacketInjection() {
		injectingPacket = true;
	}

	public static void endPacketInjection() {
		injectingPacket = false;
	}

	/** Phase 1: locate spawn target and prefetch raw .mca bytes on a background thread during resource loading. */
	public static void begin(
		final LevelStorageSource.@Nullable LevelStorageAccess access,
		final @Nullable Dynamic<?> levelDataTag
	) {
		reset();
		int sessionId = sessionCounter.incrementAndGet();
		activeSessionId = sessionId;
		Minecraft client = Minecraft.getInstance();
		WorldPreloadPlatform.SpawnTarget resolved = WorldPreloadPlatform.readSpawnTarget(
			access, levelDataTag, client
		);
		if (resolved == null) {
			activeSessionId = sessionCounter.incrementAndGet();
			return;
		}
		target = resolved;
		startMs = ClientRuntime.millis();

		int preloadRad = preloadRadius(client != null && client.options != null ? client.options.renderDistance().get() : MAX_PRELOAD_RADIUS);
		prefetchFuture = CompletableFuture.runAsync(
			() -> rawPrefetchWorker(sessionId, resolved, preloadRad),
			ClientRuntime.backgroundExecutor()
		);
	}

	public static boolean hasTarget() {
		return target != null;
	}

	public static boolean active() {
		return target != null || !handoffCache.isEmpty() || promotingLevel != null;
	}

	public static int preloadRadius(final int renderDistance) {
		return Math.max(2, Math.min(MAX_PRELOAD_RADIUS, renderDistance));
	}

	private static void rawPrefetchWorker(
		final int sessionId,
		final WorldPreloadPlatform.SpawnTarget currentTarget,
		final int radius
	) {
		if (activeSessionId != sessionId) return;
		List<ChunkPos> ordered = spiralChunks(currentTarget.chunkX(), currentTarget.chunkZ(), radius);
		Map<Long, List<ChunkPos>> byRegion = groupByRegion(ordered);
		for (Map.Entry<Long, List<ChunkPos>> entry : byRegion.entrySet()) {
			if (activeSessionId != sessionId) return;
			long regionKey = entry.getKey().longValue();
			Map<ChunkPos, WorldPreloadPlatform.RawChunk> raw = WorldPreloadPlatform.readRegionRawChunks(
				currentTarget.regionDir(),
				unpackX(regionKey),
				unpackZ(regionKey),
				entry.getValue(),
				() -> activeSessionId != sessionId
			);
			if (activeSessionId == sessionId && !raw.isEmpty()) {
				prefetchedRaw.putAll(raw);
			}
		}
	}

	/** Phase 2: build the single promotable ClientLevel once WorldStem registries and seed are ready. */
	public static boolean tryInstallFromWorldStem(final @Nullable WorldStem stem) {
		WorldPreloadPlatform.SpawnTarget currentTarget = target;
		if (currentTarget == null || stem == null) return false;

		WorldPreloadPlatform.WorldStemSettings settings = WorldPreloadPlatform.extractWorldStemSettings(
			stem, currentTarget.dimension()
		);
		if (settings == null) {
			NoLoadingScreen.LOGGER.debug("[preload] unsupported dimension {}, keeping standard placeholder", currentTarget.dimension().identifier());
			return false;
		}

		Minecraft client = Minecraft.getInstance();
		int renderDistance = Math.max(2, client.options.renderDistance().get());
		int simDistance = Math.max(2, client.options.simulationDistance().get());
		int preloadRad = preloadRadius(renderDistance);
		WorldPreloadPlatform.WorldEnvironment env = WorldPreloadPlatform.readEnvironment(
			currentTarget.access(), settings.registries()
		);

		if (!PlaceholderWorld.synthesisePromotable(
			settings,
			currentTarget.dimension(),
			currentTarget.pos(),
			currentTarget.yRot(),
			currentTarget.xRot(),
			renderDistance,
			simDistance,
			currentTarget.gameType(),
			currentTarget.mayFly(),
			currentTarget.flying(),
			env
		)) {
			return false;
		}

		stemSettings = settings;
		environment = env;
		createdChunkRadius = renderDistance;

		if (!workerStarted) {
			workerStarted = true;
			NoLoadingScreen.LOGGER.info(
				"[preload] started promotable target={} chunk={},{} renderDistance={} preloadRadius={}",
				currentTarget.dimension().identifier(),
				Integer.valueOf(currentTarget.chunkX()),
				Integer.valueOf(currentTarget.chunkZ()),
				Integer.valueOf(renderDistance),
				Integer.valueOf(preloadRad)
			);
			int sessionId = activeSessionId;
			CompletableFuture<Void> rawWait = prefetchFuture;
			CompletableFuture.runAsync(
				() -> decodeWorker(sessionId, currentTarget, settings, preloadRad, rawWait),
				ClientRuntime.backgroundExecutor()
			);
		}
		return true;
	}

	private static void decodeWorker(
		final int sessionId,
		final WorldPreloadPlatform.SpawnTarget currentTarget,
		final WorldPreloadPlatform.WorldStemSettings settings,
		final int radius,
		final @Nullable CompletableFuture<Void> rawWait
	) {
		if (rawWait != null) {
			try {
				rawWait.join();
			} catch (RuntimeException ignored) {
				// Missing prefetched entries fall back to direct read-only region access below.
			}
		}
		if (activeSessionId != sessionId) return;

		List<ChunkPos> ordered = spiralChunks(currentTarget.chunkX(), currentTarget.chunkZ(), radius);
		List<ChunkPos> missing = new ArrayList<ChunkPos>();
		for (ChunkPos pos : ordered) {
			if (!prefetchedRaw.containsKey(pos)) {
				missing.add(pos);
			}
		}
		if (!missing.isEmpty() && prefetchedRaw.isEmpty()) {
			for (Map.Entry<Long, List<ChunkPos>> entry : groupByRegion(missing).entrySet()) {
				if (activeSessionId != sessionId) return;
				long regionKey = entry.getKey().longValue();
				Map<ChunkPos, WorldPreloadPlatform.RawChunk> raw = WorldPreloadPlatform.readRegionRawChunks(
					currentTarget.regionDir(),
					unpackX(regionKey),
					unpackZ(regionKey),
					entry.getValue(),
					() -> activeSessionId != sessionId
				);
				if (activeSessionId == sessionId && !raw.isEmpty()) {
					prefetchedRaw.putAll(raw);
				}
			}
		}

		PalettedContainerFactory containerFactory = PalettedContainerFactory.create(settings.registries());
		int expectedDataVersion = WorldPreloadPlatform.currentDataVersion();

		for (ChunkPos pos : ordered) {
			if (activeSessionId != sessionId) return;
			WorldPreloadPlatform.RawChunk raw = prefetchedRaw.get(pos);
			if (raw == null) continue;
			WorldPreloadPlatform.DecodedChunk decoded = WorldPreloadPlatform.decodeChunk(
				pos.x(),
				pos.z(),
				raw.compressionId(),
				raw.compressedBytes(),
				settings.dimensionType().value(),
				containerFactory,
				expectedDataVersion
			);
			if (decoded != null && activeSessionId == sessionId) {
				readyQueue.add(decoded);
			}
		}
	}

	public static void pump(final Minecraft client) {
		if (!PlaceholderWorld.hasPreloadedTerrain() || readyQueue.isEmpty()) return;
		if (!PlaceholderWorld.bind()) return;
		try {
			ClientLevel level = client.level;
			ClientPacketListener listener = client.player != null ? client.player.connection : null;
			if (level == null || listener == null) return;
			WorldPreloadPlatform.SpawnTarget currentTarget = target;
			long deadline = System.nanoTime() + FRAME_BUDGET_NS;
			int mountedThisFrame = 0;
			while (mountedThisFrame < MAX_MOUNTS_PER_FRAME) {
				if (mountedThisFrame > 0 && System.nanoTime() >= deadline) break;
				WorldPreloadPlatform.DecodedChunk chunk = readyQueue.poll();
				if (chunk == null) break;
				if (WorldPreloadPlatform.mountChunk(listener, level, chunk, true)) {
					long key = packKey(chunk.chunkX(), chunk.chunkZ());
					preloadedChunks.add(Long.valueOf(key));
					handoffCache.put(Long.valueOf(key), chunk);
					mountedCount++;
					mountedThisFrame++;
					if (firstChunkMs < 0L && startMs >= 0L) {
						firstChunkMs = ClientRuntime.millis() - startMs;
					}
					if (currentTarget != null
						&& !playerChunkMounted
						&& chunk.chunkX() == currentTarget.chunkX()
						&& chunk.chunkZ() == currentTarget.chunkZ()) {
						playerChunkMounted = true;
						SceneRenderer.resetEnvironmentProbe(client, level);
					}
				}
			}
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	/** Validates server spawn parity and detaches the preloaded ClientLevel for in-place promotion. */
	public static boolean tryBeginPromotion(final @Nullable ClientboundLoginPacket packet) {
		WorldPreloadPlatform.WorldStemSettings settings = stemSettings;
		if (packet == null || settings == null || !PlaceholderWorld.isPromotable()) return false;

		ClientLevel candidate = PlaceholderWorld.currentLevel();
		if (candidate == null) return false;

		CommonPlayerSpawnInfo spawn = packet.commonPlayerSpawnInfo();
		boolean matches = candidate.dimension().equals(spawn.dimension())
			&& candidate.dimensionType().minY() == spawn.dimensionType().value().minY()
			&& candidate.dimensionType().height() == spawn.dimensionType().value().height()
			&& candidate.dimensionType().hasSkyLight() == spawn.dimensionType().value().hasSkyLight()
			&& candidate.isDebug() == spawn.isDebug()
			&& settings.isFlat() == spawn.isFlat()
			&& settings.seaLevel() == spawn.seaLevel()
			&& settings.hardcore() == packet.hardcore()
			&& settings.biomeZoomSeed() == spawn.seed();
		if (!matches) {
			NoLoadingScreen.LOGGER.info(
				"[preload] login metadata diverged (dim={} minY={} height={} sky={} debug={} flat={} sea={} hardcore={} seed={}); rebuilding",
				Boolean.valueOf(candidate.dimension().equals(spawn.dimension())),
				Boolean.valueOf(candidate.dimensionType().minY() == spawn.dimensionType().value().minY()),
				Boolean.valueOf(candidate.dimensionType().height() == spawn.dimensionType().value().height()),
				Boolean.valueOf(candidate.dimensionType().hasSkyLight() == spawn.dimensionType().value().hasSkyLight()),
				Boolean.valueOf(candidate.isDebug() == spawn.isDebug()),
				Boolean.valueOf(settings.isFlat() == spawn.isFlat()),
				Boolean.valueOf(settings.seaLevel() == spawn.seaLevel()),
				Boolean.valueOf(settings.hardcore() == packet.hardcore()),
				Boolean.valueOf(settings.biomeZoomSeed() == spawn.seed())
			);
			return false;
		}

		activeSessionId = sessionCounter.incrementAndGet();
		readyQueue.clear();
		handoffCache.clear();
		prefetchedRaw.clear();

		ClientLevel promoted = PlaceholderWorld.releaseForPromotion();
		if (promoted == null) return false;

		if (syncedClientView == null) {
			LookSnapshot snap;
			synchronized (LOOK_LOCK) {
				snap = latestLook;
			}
			WorldPreloadPlatform.SpawnTarget currentTarget = target;
			if (snap != null) {
				syncedClientView = new SyncedClientView(snap.originPos(), snap.yRot(), snap.xRot());
			} else if (currentTarget != null) {
				syncedClientView = new SyncedClientView(currentTarget.pos(), currentTarget.yRot(), currentTarget.xRot());
			}
		}

		seededRealChunks.clear();
		seededRealChunks.addAll(preloadedChunks);
		preloadedChunks.clear();
		promotingLevel = promoted;
		promotionPendingConsume = true;

		long totalMs = startMs >= 0L ? ClientRuntime.millis() - startMs : -1L;
		NoLoadingScreen.LOGGER.info(
			"[preload] promoting in-place level mountedChunks={} firstChunk={}ms total={}ms playerChunk={}",
			Integer.valueOf(mountedCount),
			Long.valueOf(firstChunkMs),
			Long.valueOf(totalMs),
			Boolean.valueOf(playerChunkMounted)
		);
		return true;
	}

	public static boolean hasPendingPromotion() {
		return promotionPendingConsume && promotingLevel != null;
	}

	public static ClientLevel consumePromotedLevel(
		final ClientPacketListener realListener,
		final ClientLevel.ClientLevelData levelData,
		final int serverChunkRadius,
		final int simDist
	) {
		ClientLevel promoted = promotingLevel;
		if (promoted == null) {
			throw new IllegalStateException("No promotable ClientLevel pending");
		}
		promotionPendingConsume = false;
		int renderDistance = Math.max(2, Minecraft.getInstance().options.renderDistance().get());
		int targetRadius = Math.max(serverChunkRadius, renderDistance);
		int resizeArg = targetRadius != createdChunkRadius ? targetRadius : 0;
		((PromotableClientLevel) promoted).nls$promote(realListener, levelData, resizeArg, simDist);
		WorldPreloadPlatform.seedConnectionClock(realListener, realListener.registryAccess(), environment);
		return promoted;
	}

	public static boolean isPromotingLevel(final @Nullable ClientLevel candidate) {
		return candidate != null && candidate == promotingLevel;
	}

	public static void finishPromotion() {
		promotingLevel = null;
		promotionPendingConsume = false;
		stemSettings = null;
		environment = null;
		target = null;
		syncedClientView = null;
	}

	public static boolean isLookFrozen() {
		return lookFrozen;
	}

	public static void publishLookAngles(final float yRot, final float xRot) {
		if (!Float.isFinite(yRot) || !Float.isFinite(xRot)) return;
		synchronized (LOOK_LOCK) {
			if (lookFrozen || lookClaimed) return;
			WorldPreloadPlatform.SpawnTarget current = target;
			if (current == null) return;
			latestLook = new LookSnapshot(current.dimension(), current.pos(), yRot, xRot);
		}
	}

	public static @Nullable SyncedClientView consumeSyncedClientView() {
		SyncedClientView view = syncedClientView;
		syncedClientView = null;
		return view;
	}

	public static void applyServerLookSync(final MinecraftServer server, final ServerPlayer player) {
		if (!(server instanceof IntegratedServer integrated) || !integrated.isSingleplayerOwner(player.nameAndId())) {
			return;
		}
		LookSnapshot snap;
		synchronized (LOOK_LOCK) {
			if (lookClaimed || latestLook == null) return;
			lookClaimed = true;
			lookFrozen = true;
			snap = latestLook;
		}
		if (!player.level().dimension().equals(snap.dimension())
			|| player.isSleeping()
			|| player.isDeadOrDying()
			|| !Float.isFinite(snap.yRot())
			|| !Float.isFinite(snap.xRot())) {
			return;
		}
		player.absSnapTo(player.getX(), player.getY(), player.getZ(), snap.yRot(), snap.xRot());
		syncedClientView = new SyncedClientView(player.position(), snap.yRot(), snap.xRot());
	}

	public static void prepareHandoff() {
		activeSessionId = sessionCounter.incrementAndGet();
		WorldPreloadPlatform.DecodedChunk chunk;
		while ((chunk = readyQueue.poll()) != null) {
			handoffCache.put(Long.valueOf(packKey(chunk.chunkX(), chunk.chunkZ())), chunk);
		}
		prefetchedRaw.clear();
		if (workerStarted || mountedCount > 0 || !handoffCache.isEmpty()) {
			long totalMs = startMs >= 0L ? ClientRuntime.millis() - startMs : -1L;
			NoLoadingScreen.LOGGER.info(
				"[preload] mountedChunks={} cachedForHandoff={} firstChunk={}ms total={}ms playerChunk={}",
				Integer.valueOf(mountedCount),
				Integer.valueOf(handoffCache.size()),
				Long.valueOf(firstChunkMs),
				Long.valueOf(totalMs),
				Boolean.valueOf(playerChunkMounted)
			);
		}
	}

	public static void seedRealLevel(
		final Minecraft client,
		final ClientPacketListener listener,
		final @Nullable ClientLevel realLevel,
		final int serverChunkRadius
	) {
		if (isPromotingLevel(realLevel)) {
			handoffCache.clear();
			target = null;
			return;
		}
		WorldPreloadPlatform.SpawnTarget currentTarget = target;
		if (realLevel == null || currentTarget == null || handoffCache.isEmpty()) {
			handoffCache.clear();
			target = null;
			return;
		}
		try {
			ResourceKey<Level> targetDim = currentTarget.dimension();
			if (!realLevel.dimension().equals(targetDim)) {
				return;
			}
			int centerX = currentTarget.chunkX();
			int centerZ = currentTarget.chunkZ();
			realLevel.getChunkSource().updateViewCenter(centerX, centerZ);
			for (WorldPreloadPlatform.DecodedChunk chunk : handoffCache.values()) {
				int dist = Math.max(Math.abs(chunk.chunkX() - centerX), Math.abs(chunk.chunkZ() - centerZ));
				if (dist <= serverChunkRadius && WorldPreloadPlatform.mountChunk(listener, realLevel, chunk, false)) {
					seededRealChunks.add(Long.valueOf(packKey(chunk.chunkX(), chunk.chunkZ())));
				}
			}
			if (!seededRealChunks.isEmpty()) {
				realLevel.pollLightUpdates();
				SceneRenderer.resetEnvironmentProbe(client, realLevel);
				NoLoadingScreen.LOGGER.info("[preload] seededRealChunks={}", Integer.valueOf(seededRealChunks.size()));
			}
		} finally {
			handoffCache.clear();
			target = null;
		}
	}

	public static void onAuthoritativeChunk(final int chunkX, final int chunkZ) {
		seededRealChunks.remove(Long.valueOf(packKey(chunkX, chunkZ)));
	}

	public static boolean isUnverifiedSeed(final ChunkPos pos) {
		return !seededRealChunks.isEmpty() && seededRealChunks.contains(Long.valueOf(packKey(pos.x(), pos.z())));
	}

	public static void reset() {
		activeSessionId = sessionCounter.incrementAndGet();
		target = null;
		stemSettings = null;
		environment = null;
		prefetchFuture = null;
		workerStarted = false;
		createdChunkRadius = 0;
		promotingLevel = null;
		promotionPendingConsume = false;
		prefetchedRaw.clear();
		readyQueue.clear();
		handoffCache.clear();
		preloadedChunks.clear();
		seededRealChunks.clear();
		startMs = -1L;
		firstChunkMs = -1L;
		mountedCount = 0;
		playerChunkMounted = false;
		injectingPacket = false;
		synchronized (LOOK_LOCK) {
			latestLook = null;
			lookFrozen = false;
			lookClaimed = false;
			syncedClientView = null;
		}
	}

	public static List<ChunkPos> spiralChunks(final int centerX, final int centerZ, final int radius) {
		List<ChunkPos> ordered = new ArrayList<ChunkPos>((2 * radius + 1) * (2 * radius + 1));
		ordered.add(new ChunkPos(centerX, centerZ));
		for (int r = 1; r <= radius; r++) {
			for (int dx = -r; dx <= r; dx++) {
				ordered.add(new ChunkPos(centerX + dx, centerZ - r));
			}
			for (int dz = -r + 1; dz <= r; dz++) {
				ordered.add(new ChunkPos(centerX + r, centerZ + dz));
			}
			for (int dx = r - 1; dx >= -r; dx--) {
				ordered.add(new ChunkPos(centerX + dx, centerZ + r));
			}
			for (int dz = r - 1; dz >= -r + 1; dz--) {
				ordered.add(new ChunkPos(centerX - r, centerZ + dz));
			}
		}
		return ordered;
	}

	private static Map<Long, List<ChunkPos>> groupByRegion(final List<ChunkPos> chunks) {
		Map<Long, List<ChunkPos>> byRegion = new LinkedHashMap<Long, List<ChunkPos>>();
		for (ChunkPos pos : chunks) {
			long regionKey = packKey(pos.x() >> 5, pos.z() >> 5);
			byRegion.computeIfAbsent(Long.valueOf(regionKey), ignored -> new ArrayList<ChunkPos>()).add(pos);
		}
		return byRegion;
	}

	private static long packKey(final int x, final int z) {
		return ((long) x & 0xFFFFFFFFL) | (((long) z & 0xFFFFFFFFL) << 32);
	}

	private static int unpackX(final long packed) {
		return (int) packed;
	}

	private static int unpackZ(final long packed) {
		return (int) (packed >>> 32);
	}
}
