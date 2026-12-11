package io.github.bingkkni.noloadingscreen.core;

import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jspecify.annotations.Nullable;

/** Pipelined singleplayer save preloading, in-place promotion, and seamless motion/pose handoff. */
public final class WorldPreload {
	public static final int MAX_PRELOAD_RADIUS = 4;
	private static final int MAX_MOUNTS_PER_FRAME = 6;
	private static final long FRAME_BUDGET_NS = 4_000_000L;
	private static final double MAX_PRELOAD_TRAVEL_DIST = 64.0;
	private static final double TELEPORT_MATCH_SQR = 0.05 * 0.05;
	// The client can continue moving while the server finishes login after claiming its snapshot.
	private static final double LIVE_POS_KEEP_SQR = MAX_PRELOAD_TRAVEL_DIST * MAX_PRELOAD_TRAVEL_DIST;

	@FunctionalInterface
	public interface SeedChecker {
		boolean contains(int chunkX, int chunkZ);
	}

	private static final AtomicInteger sessionCounter = new AtomicInteger();
	private static volatile int activeSessionId;
	private static volatile WorldPreloadPlatform.@Nullable SpawnTarget target;
	private static volatile WorldPreloadPlatform.@Nullable WorldStemSettings stemSettings;
	private static volatile WorldPreloadPlatform.@Nullable WorldEnvironment environment;
	private static volatile long @Nullable [] prefetchKeys;
	private static volatile @Nullable AtomicReferenceArray<AnvilRegionReader.RawChunk> prefetchRawArray;
	private static volatile boolean prefetchDone;
	private static final Object PREFETCH_SIGNAL = new Object();
	private static volatile boolean workerStarted;
	private static volatile int createdChunkRadius;

	private static volatile @Nullable ClientLevel promotingLevel;
	private static volatile boolean promotionPendingConsume;
	private static volatile boolean promotedSession;
	private static volatile boolean pendingInitialTeleportPreserve;
	private static volatile int postPromotionAttributeGuardTicks;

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

	private static final Object STATE_LOCK = new Object();
	private static @Nullable PreloadMotionState latestClientState;
	private static boolean serverSyncClaimed;
	private static volatile boolean serverSyncApplied;
	private static double serverSyncedX;
	private static double serverSyncedY;
	private static double serverSyncedZ;
	private static volatile @Nullable PreloadMotionState promotedClientState;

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

	/** Phase 1: locate spawn target and prefetch raw .mca bytes in spawn-first spiral order. */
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

		int preloadRad = preloadRadius(WorldPreloadPlatform.renderDistance(client));
		long[] spiral = AnvilRegionReader.spiralChunks(resolved.chunkX(), resolved.chunkZ(), preloadRad);
		AtomicReferenceArray<AnvilRegionReader.RawChunk> rawArray = new AtomicReferenceArray<AnvilRegionReader.RawChunk>(spiral.length);
		prefetchKeys = spiral;
		prefetchRawArray = rawArray;
		prefetchDone = false;

		CompletableFuture.runAsync(
			() -> rawPrefetchWorker(sessionId, resolved, spiral, rawArray),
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
		final long[] spiral,
		final AtomicReferenceArray<AnvilRegionReader.RawChunk> rawArray
	) {
		try {
			List<AnvilRegionReader.RegionBatch> batches = AnvilRegionReader.groupByRegion(spiral);
			for (AnvilRegionReader.RegionBatch batch : batches) {
				if (activeSessionId != sessionId) return;
				AnvilRegionReader.readRegionBatch(
					currentTarget.regionDir(),
					batch,
					spiral,
					rawArray,
					() -> activeSessionId != sessionId,
					PREFETCH_SIGNAL
				);
			}
		} finally {
			if (activeSessionId == sessionId) {
				prefetchDone = true;
			}
			synchronized (PREFETCH_SIGNAL) {
				PREFETCH_SIGNAL.notifyAll();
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
			NoLoadingScreen.LOGGER.debug(
				"[preload] unsupported dimension {}, keeping standard placeholder",
				currentTarget.dimensionId()
			);
			return false;
		}

		Minecraft client = Minecraft.getInstance();
		int renderDistance = Math.max(2, WorldPreloadPlatform.renderDistance(client));
		int simDistance = Math.max(2, WorldPreloadPlatform.simulationDistance(client));
		int preloadRad = preloadRadius(renderDistance);
		WorldPreloadPlatform.WorldEnvironment env = WorldPreloadPlatform.readEnvironment(
			currentTarget.access(), settings.registries()
		);

		if (!PlaceholderWorld.synthesisePromotable(
			settings,
			currentTarget.dimension(),
			currentTarget.dimensionId(),
			currentTarget.pos(),
			currentTarget.yRot(),
			currentTarget.xRot(),
			renderDistance,
			simDistance,
			currentTarget.gameType(),
			currentTarget.mayFly(),
			currentTarget.flying(),
			currentTarget.movementAllowed(),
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
				currentTarget.dimensionId(),
				Integer.valueOf(currentTarget.chunkX()),
				Integer.valueOf(currentTarget.chunkZ()),
				Integer.valueOf(renderDistance),
				Integer.valueOf(preloadRad)
			);
			int sessionId = activeSessionId;
			CompletableFuture.runAsync(
				() -> decodeWorker(sessionId, currentTarget, settings, preloadRad),
				ClientRuntime.backgroundExecutor()
			);
		}
		return true;
	}

	private static void decodeWorker(
		final int sessionId,
		final WorldPreloadPlatform.SpawnTarget currentTarget,
		final WorldPreloadPlatform.WorldStemSettings settings,
		final int radius
	) {
		long[] spiral = prefetchKeys;
		AtomicReferenceArray<AnvilRegionReader.RawChunk> rawArray = prefetchRawArray;
		if (spiral == null || rawArray == null) {
			spiral = AnvilRegionReader.spiralChunks(currentTarget.chunkX(), currentTarget.chunkZ(), radius);
			rawArray = new AtomicReferenceArray<AnvilRegionReader.RawChunk>(spiral.length);
			for (AnvilRegionReader.RegionBatch batch : AnvilRegionReader.groupByRegion(spiral)) {
				if (activeSessionId != sessionId) return;
				AnvilRegionReader.readRegionBatch(
					currentTarget.regionDir(), batch, spiral, rawArray, () -> activeSessionId != sessionId, null
				);
			}
			prefetchDone = true;
		}

		Object decoderContext = WorldPreloadPlatform.createDecoderContext(settings);
		int expectedDataVersion = WorldPreloadPlatform.currentDataVersion();

		for (int i = 0; i < spiral.length; i++) {
			if (activeSessionId != sessionId) return;
			AnvilRegionReader.RawChunk raw = awaitRawChunk(sessionId, rawArray, i);
			if (activeSessionId != sessionId) return;
			if (raw == null) continue;

			long key = spiral[i];
			WorldPreloadPlatform.DecodedChunk decoded = WorldPreloadPlatform.decodeChunk(
				AnvilRegionReader.unpackX(key),
				AnvilRegionReader.unpackZ(key),
				raw,
				settings,
				decoderContext,
				expectedDataVersion
			);
			if (decoded != null && activeSessionId == sessionId) {
				readyQueue.add(decoded);
			}
		}
	}

	private static AnvilRegionReader.@Nullable RawChunk awaitRawChunk(
		final int sessionId,
		final AtomicReferenceArray<AnvilRegionReader.RawChunk> rawArray,
		final int index
	) {
		AnvilRegionReader.RawChunk raw = rawArray.get(index);
		if (raw != null || prefetchDone || activeSessionId != sessionId) {
			return raw;
		}
		synchronized (PREFETCH_SIGNAL) {
			while ((raw = rawArray.get(index)) == null && !prefetchDone && activeSessionId == sessionId) {
				try {
					PREFETCH_SIGNAL.wait(50L);
				} catch (InterruptedException ignored) {
					Thread.currentThread().interrupt();
					return rawArray.get(index);
				}
			}
		}
		return raw;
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
					long key = AnvilRegionReader.packKey(chunk.chunkX(), chunk.chunkZ());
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
			if (mountedThisFrame > 0) {
				WorldPreloadPlatform.flushLightUpdates(level);
			}
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	/** Validates server spawn parity and detaches the preloaded ClientLevel for in-place promotion. */
	public static boolean tryBeginPromotion(final @Nullable Object loginPacket) {
		WorldPreloadPlatform.WorldStemSettings settings = stemSettings;
		if (loginPacket == null || settings == null || !PlaceholderWorld.isPromotable()) return false;

		ClientLevel candidate = PlaceholderWorld.currentLevel();
		if (candidate == null) return false;
		if (!WorldPreloadPlatform.matchesLoginMetadata(candidate, settings, loginPacket)) {
			return false;
		}

		PreloadMotionState captured = PlaceholderWorld.capturePromotedMotionState();
		if (captured == null) {
			synchronized (STATE_LOCK) {
				captured = latestClientState;
			}
		}

		activeSessionId = sessionCounter.incrementAndGet();
		readyQueue.clear();
		handoffCache.clear();
		prefetchKeys = null;
		prefetchRawArray = null;
		prefetchDone = true;

		ClientLevel promoted = PlaceholderWorld.releaseForPromotion();
		if (promoted == null) return false;

		promotedClientState = captured;
		promotedSession = true;
		pendingInitialTeleportPreserve = serverSyncApplied;
		postPromotionAttributeGuardTicks = 4;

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
		int renderDistance = Math.max(2, WorldPreloadPlatform.renderDistance(Minecraft.getInstance()));
		int targetRadius = Math.max(serverChunkRadius, renderDistance);
		int resizeArg = targetRadius != createdChunkRadius ? targetRadius : 0;
		if (ClientDiagnostics.ENABLED) ClientDiagnostics.event("promotion.radius", "created=" + createdChunkRadius
			+ " server=" + serverChunkRadius + " target=" + targetRadius + " resize=" + resizeArg);
		((PromotableClientLevel) promoted).nls$promote(realListener, levelData, resizeArg, simDist);
		WorldPreloadPlatform.seedConnectionClock(realListener, realListener.registryAccess(), environment);
		return promoted;
	}

	public static boolean isPromotingLevel(final @Nullable ClientLevel candidate) {
		return candidate != null && candidate == promotingLevel;
	}

	public static boolean isPromotedSession() {
		return promotedSession;
	}

	public static void finishPromotion() {
		promotingLevel = null;
		promotionPendingConsume = false;
		stemSettings = null;
		environment = null;
		target = null;
	}

	public static void publishClientState(final @Nullable PreloadMotionState state) {
		if (state == null || !state.isFinite()) return;
		synchronized (STATE_LOCK) {
			if (serverSyncClaimed || target == null) return;
			latestClientState = state;
		}
	}

	public static void applyServerSync(final MinecraftServer server, final ServerPlayer player) {
		if (!WorldPreloadPlatform.isSingleplayerOwner(server, player)) {
			return;
		}
		PreloadMotionState snap;
		synchronized (STATE_LOCK) {
			if (serverSyncClaimed || latestClientState == null) return;
			serverSyncClaimed = true;
			snap = latestClientState;
		}
		if (WorldPreloadPlatform.applyServerMotionSync(player, snap, MAX_PRELOAD_TRAVEL_DIST)) {
			serverSyncedX = player.getX();
			serverSyncedY = player.getY();
			serverSyncedZ = player.getZ();
			serverSyncApplied = true;
		}
	}

	public static void applyPromotedClientState(final @Nullable LocalPlayer player) {
		PreloadMotionState state = promotedClientState;
		promotedClientState = null;
		if (player == null || state == null) return;
		boolean keepPosition = serverSyncApplied;
		WorldPreloadPlatform.applyClientMotionState(player, state, keepPosition, true);
	}

	public static void preserveAcrossInitialTeleport(
		final @Nullable LocalPlayer player,
		final double packetX,
		final double packetY,
		final double packetZ,
		final Runnable vanillaHandleMovePlayer
	) {
		if (!pendingInitialTeleportPreserve || player == null) {
			vanillaHandleMovePlayer.run();
			return;
		}
		pendingInitialTeleportPreserve = false;
		if (ClientDiagnostics.ENABLED) ClientDiagnostics.event("initial-teleport", "packet=" + packetX + "," + packetY + "," + packetZ
			+ " snapshot=" + serverSyncedX + "," + serverSyncedY + "," + serverSyncedZ
			+ " live=" + player.getX() + "," + player.getY() + "," + player.getZ());
		double dxPacket = packetX - serverSyncedX;
		double dyPacket = packetY - serverSyncedY;
		double dzPacket = packetZ - serverSyncedZ;
		if (dxPacket * dxPacket + dyPacket * dyPacket + dzPacket * dzPacket > TELEPORT_MATCH_SQR) {
			ClientDiagnostics.event("initial-teleport", "serverAdjusted=true preserve=false");
			// A mod teleported the player to another location on join; defer to authoritative packet.
			vanillaHandleMovePlayer.run();
			return;
		}

		boolean keepPos = !player.isPassenger();
		PreloadMotionState live = WorldPreloadPlatform.captureClientMotionState(
			player, WorldPreloadPlatform.dimensionId(player), null, null, keepPos
		);
		vanillaHandleMovePlayer.run();

		double dxLive = live.x - serverSyncedX;
		double dyLive = live.y - serverSyncedY;
		double dzLive = live.z - serverSyncedZ;
		boolean keepLivePos = dxLive * dxLive + dyLive * dyLive + dzLive * dzLive <= LIVE_POS_KEEP_SQR;
		if (ClientDiagnostics.ENABLED) ClientDiagnostics.event("initial-teleport", "preserve=" + keepLivePos
			+ " distance=" + Math.sqrt(dxLive * dxLive + dyLive * dyLive + dzLive * dzLive));
		if (!keepLivePos) {
			live = new PreloadMotionState(
				live.dimensionId,
				serverSyncedX, serverSyncedY, serverSyncedZ,
				serverSyncedX, serverSyncedY, serverSyncedZ,
				live.vx, live.vy, live.vz,
				live.yRot, live.xRot,
				live.bob, live.oBob,
				live.xBob, live.yBob, live.xBobO, live.yBobO,
				live.sprinting, live.crouching, live.onGround,
				live.mayFly, live.flying, keepPos
			);
		}
		WorldPreloadPlatform.applyClientMotionState(player, live, keepPos, false);
	}

	public static void onUpdateAttributes(final @Nullable LocalPlayer player) {
		if (postPromotionAttributeGuardTicks > 0 && player != null) {
			WorldPreloadPlatform.ensureSprintingModifierAfterAttributes(player);
		}
	}

	public static void tickPostPromotion() {
		if (postPromotionAttributeGuardTicks > 0) {
			postPromotionAttributeGuardTicks--;
		}
	}

	public static void endPromotedSession() {
		promotedSession = false;
		promotedClientState = null;
	}

	public static void prepareHandoff() {
		activeSessionId = sessionCounter.incrementAndGet();
		WorldPreloadPlatform.DecodedChunk chunk;
		while ((chunk = readyQueue.poll()) != null) {
			handoffCache.put(Long.valueOf(AnvilRegionReader.packKey(chunk.chunkX(), chunk.chunkZ())), chunk);
		}
		prefetchKeys = null;
		prefetchRawArray = null;
		prefetchDone = true;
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
					seededRealChunks.add(Long.valueOf(AnvilRegionReader.packKey(chunk.chunkX(), chunk.chunkZ())));
				}
			}
			if (!seededRealChunks.isEmpty()) {
				WorldPreloadPlatform.flushLightUpdates(realLevel);
				SceneRenderer.resetEnvironmentProbe(client, realLevel);
				NoLoadingScreen.LOGGER.info("[preload] seededRealChunks={}", Integer.valueOf(seededRealChunks.size()));
			}
		} finally {
			handoffCache.clear();
			target = null;
		}
	}

	public static void onAuthoritativeChunk(final int chunkX, final int chunkZ) {
		seededRealChunks.remove(Long.valueOf(AnvilRegionReader.packKey(chunkX, chunkZ)));
	}

	public static boolean isUnverifiedSeed(final int chunkX, final int chunkZ) {
		return !seededRealChunks.isEmpty() && seededRealChunks.contains(Long.valueOf(AnvilRegionReader.packKey(chunkX, chunkZ)));
	}

	public static boolean isUnverifiedSeed(final ChunkPos pos) {
		return WorldPreloadPlatform.isUnverifiedSeed(pos, WorldPreload::isUnverifiedSeed);
	}

	public static void reset() {
		activeSessionId = sessionCounter.incrementAndGet();
		target = null;
		stemSettings = null;
		environment = null;
		prefetchKeys = null;
		prefetchRawArray = null;
		prefetchDone = true;
		synchronized (PREFETCH_SIGNAL) {
			PREFETCH_SIGNAL.notifyAll();
		}
		workerStarted = false;
		createdChunkRadius = 0;
		promotingLevel = null;
		promotionPendingConsume = false;
		promotedSession = false;
		pendingInitialTeleportPreserve = false;
		postPromotionAttributeGuardTicks = 0;
		readyQueue.clear();
		handoffCache.clear();
		preloadedChunks.clear();
		seededRealChunks.clear();
		startMs = -1L;
		firstChunkMs = -1L;
		mountedCount = 0;
		playerChunkMounted = false;
		injectingPacket = false;
		synchronized (STATE_LOCK) {
			latestClientState = null;
			serverSyncClaimed = false;
			serverSyncApplied = false;
			serverSyncedX = 0.0;
			serverSyncedY = 0.0;
			serverSyncedZ = 0.0;
			promotedClientState = null;
		}
	}
}
