package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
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
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.server.ServerWorld;
import net.minecraft.util.RegistryKey;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.world.World;
import net.minecraft.world.storage.IServerConfiguration;
import net.minecraft.world.storage.SaveFormat;

/** Pipelined singleplayer save preloading, in-place promotion, and seamless motion/pose handoff (1.16.5). */
public final class WorldPreload {
	public static final int MAX_PRELOAD_RADIUS = 4;
	private static final int MAX_MOUNTS_PER_FRAME = 6;
	private static final long FRAME_BUDGET_NS = 4_000_000L;
	private static final double MAX_PRELOAD_TRAVEL_DIST = 64.0;
	private static final double TELEPORT_MATCH_SQR = 0.05 * 0.05;
	// The client can continue moving while the server finishes login after claiming its snapshot.
	private static final double LIVE_POS_KEEP_SQR = MAX_PRELOAD_TRAVEL_DIST * MAX_PRELOAD_TRAVEL_DIST;

	private static final AtomicInteger sessionCounter = new AtomicInteger();
	private static volatile int activeSessionId;
	private static volatile @Nullable NewWorldPreview newWorldPreview;
	@Nullable private static volatile WorldPreloadPlatform.SpawnTarget target;
	@Nullable private static volatile WorldPreloadPlatform.WorldStemSettings stemSettings;
	@Nullable private static volatile long[] prefetchKeys;
	@Nullable private static volatile AtomicReferenceArray<AnvilRegionReader.RawChunk> prefetchRawArray;
	private static volatile boolean prefetchDone;
	private static final Object PREFETCH_SIGNAL = new Object();
	private static volatile boolean workerStarted;
	private static volatile int createdChunkRadius;

	@Nullable private static volatile ClientWorld promotingLevel;
	private static volatile boolean promotionPendingConsume;
	private static volatile boolean promotedSession;
	private static volatile boolean pendingInitialTeleportPreserve;
	private static volatile int postPromotionAttributeGuardTicks;
	private static final int PROMOTED_VIEW_GUARD_TICKS = 40;
	private static volatile int promotedViewGuardTicks;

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
	@Nullable private static PreloadMotionState latestClientState;
	private static boolean serverSyncClaimed;
	private static volatile boolean serverSyncApplied;
	private static double serverSyncedX;
	private static double serverSyncedY;
	private static double serverSyncedZ;
	@Nullable private static volatile PreloadMotionState promotedClientState;
	@Nullable private static volatile PreloadMotionState pendingLiveAdvance;
	@Nullable private static volatile float[] pendingInitialLook;
	private static volatile boolean pendingInitialLookPreserve;
	@Nullable private static volatile WorldPreloadPlatform.SpawnTarget creationPreviewAnchor;
	private static boolean creationAnchorClaimed;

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

	public static void begin(@Nullable final SaveFormat.LevelSave access) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		reset();
		final int sessionId = sessionCounter.incrementAndGet();
		activeSessionId = sessionId;
		Minecraft client = Minecraft.getInstance();
		final WorldPreloadPlatform.SpawnTarget resolved = WorldPreloadPlatform.readSpawnTarget(access, client);
		if (resolved == null) {
			activeSessionId = sessionCounter.incrementAndGet();
			return;
		}
		target = resolved;
		startMs = ClientRuntime.millis();

		int preloadRad = preloadRadius(WorldPreloadPlatform.renderDistance(client));
		final long[] spiral = AnvilRegionReader.spiralChunks(resolved.chunkX(), resolved.chunkZ(), preloadRad);
		final AtomicReferenceArray<AnvilRegionReader.RawChunk> rawArray =
			new AtomicReferenceArray<AnvilRegionReader.RawChunk>(spiral.length);
		prefetchKeys = spiral;
		prefetchRawArray = rawArray;
		prefetchDone = false;

		CompletableFuture.runAsync(
			new Runnable() {
				@Override
				public void run() {
					rawPrefetchWorker(sessionId, resolved, spiral, rawArray);
				}
			},
			ClientRuntime.backgroundExecutor()
		);
	}

	public static void beginNewWorld(@Nullable final DynamicRegistries.Impl registries, @Nullable final IServerConfiguration worldData) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		reset();
		if (registries == null || worldData == null) return;
		try {
			WorldPreloadPlatform.WorldStemSettings settings = WorldPreloadPlatform.extractWorldStemSettings(registries, worldData, World.OVERWORLD);
			if (settings == null) return;
			startMs = ClientRuntime.millis();
			int radius = preloadRadius(WorldPreloadPlatform.renderDistance(Minecraft.getInstance()));
			newWorldPreview = new NewWorldPreview(activeSessionId, worldData, settings, radius);
		} catch (RuntimeException | LinkageError failure) {
			NoLoadingScreen.LOGGER.warn("[preload] could not prepare the creation preview: {}", failure.toString());
		}
	}

	static boolean isNewWorldPreview() {
		return newWorldPreview != null;
	}

	public static boolean isAwaitingNewWorld() {
		NewWorldPreview preview = newWorldPreview;
		return preview != null && preview.isObserving();
	}

	public static void observeNewWorld(final MinecraftServer server) {
		NewWorldPreview preview = newWorldPreview;
		if (preview == null || !preview.isObserving() || !WorldPreloadPlatform.isIntegratedServer(server)
			|| preview.worldData != server.getWorldData() || !server.isSameThread()) return;
		try {
			ServerWorld overworld = server.overworld();
			if (overworld == null) return;
			if (preview.spawn() == null) {
				WorldPreloadPlatform.SpawnTarget spawn = WorldPreloadPlatform.newWorldSpawn(server, overworld);
				if (spawn == null || !publishNewWorldSpawn(preview.sessionId, spawn, WorldPreloadPlatform.newWorldEnvironment(overworld))) return;
			}
			preview.capture((x, z) -> WorldPreloadPlatform.snapshotGeneratedChunk(overworld, x, z));
		} catch (RuntimeException | LinkageError failure) {
			preview.stopObserving();
			NoLoadingScreen.LOGGER.warn("[preload] could not snapshot generated terrain: {}", failure.toString());
		}
	}

	static boolean publishNewWorldSpawn(
		final int sessionId, final WorldPreloadPlatform.SpawnTarget spawn, final WorldPreloadPlatform.WorldEnvironment env
	) {
		synchronized (STATE_LOCK) {
			NewWorldPreview preview = newWorldPreview;
			if (preview != null && sessionId == activeSessionId && preview.publish(spawn, env)) {
				creationPreviewAnchor = spawn;
				return true;
			}
			return false;
		}
	}

	public static void enqueueGeneratedChunk(final int sessionId, final WorldPreloadPlatform.DecodedChunk decoded) {
		synchronized (STATE_LOCK) {
			if (sessionId == activeSessionId && isAwaitingNewWorld()) readyQueue.add(decoded);
		}
	}

	private static boolean stopPreviewSession() {
		synchronized (STATE_LOCK) {
			activeSessionId = sessionCounter.incrementAndGet();
			NewWorldPreview preview = newWorldPreview;
			if (preview == null) return false;
			preview.stopObserving();
			newWorldPreview = null;
			readyQueue.clear();
			return true;
		}
	}

	public static boolean hasTarget() {
		return target != null;
	}

	public static boolean active() {
		return newWorldPreview != null || target != null || !handoffCache.isEmpty() || promotingLevel != null;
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
		BooleanSupplier aborted = () -> activeSessionId != sessionId;
		try {
			List<AnvilRegionReader.RegionBatch> batches = AnvilRegionReader.groupByRegion(spiral);
			for (AnvilRegionReader.RegionBatch batch : batches) {
				if (activeSessionId != sessionId) return;
				AnvilRegionReader.readRegionBatch(
					currentTarget.regionDir(),
					batch,
					spiral,
					rawArray,
					aborted,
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

	public static boolean tryInstallFromWorldStem(
		@Nullable final DynamicRegistries.Impl registries,
		@Nullable final IServerConfiguration worldData
	) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		final WorldPreloadPlatform.SpawnTarget currentTarget = target;
		if (currentTarget == null || registries == null || worldData == null) return false;

		final WorldPreloadPlatform.WorldStemSettings settings = WorldPreloadPlatform.extractWorldStemSettings(
			registries, worldData, currentTarget.dimension()
		);
		if (settings == null) {
			NoLoadingScreen.LOGGER.debug("[preload] unsupported dimension {}, keeping standard placeholder", currentTarget.dimensionId());
			return false;
		}

		Minecraft client = Minecraft.getInstance();
		int renderDistance = Math.max(2, WorldPreloadPlatform.renderDistance(client));
		final int preloadRad = preloadRadius(renderDistance);
		WorldPreloadPlatform.WorldEnvironment env = WorldPreloadPlatform.readEnvironment(currentTarget.access());

		if (!installPromotable(currentTarget, settings, env, renderDistance)) return false;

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
			final int sessionId = activeSessionId;
			CompletableFuture.runAsync(
				new Runnable() {
					@Override
					public void run() {
						decodeWorker(sessionId, currentTarget, settings, preloadRad);
					}
				},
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
			BooleanSupplier aborted = () -> activeSessionId != sessionId;
			for (AnvilRegionReader.RegionBatch batch : AnvilRegionReader.groupByRegion(spiral)) {
				if (activeSessionId != sessionId) return;
				AnvilRegionReader.readRegionBatch(currentTarget.regionDir(), batch, spiral, rawArray, aborted, null);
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
			if (decoded != null) {
				synchronized (STATE_LOCK) {
					if (activeSessionId == sessionId) readyQueue.add(decoded);
				}
			}
		}
	}

	@Nullable
	private static AnvilRegionReader.RawChunk awaitRawChunk(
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

	private static boolean installPromotable(
		final WorldPreloadPlatform.SpawnTarget spawn,
		final WorldPreloadPlatform.WorldStemSettings settings, final WorldPreloadPlatform.WorldEnvironment env,
		final int renderDistance
	) {
		if (!PlaceholderWorld.synthesisePromotable(
			settings,
			spawn.dimension(),
			spawn.dimensionId(),
			spawn.pos(),
			spawn.yRot(),
			spawn.xRot(),
			renderDistance,
			spawn.gameType(),
			spawn.mayFly(),
			spawn.flying(),
			spawn.movementAllowed(),
			env
		)) {
			return false;
		}

		stemSettings = settings;
		createdChunkRadius = renderDistance;
		return true;
	}

	private static boolean installCreationPreview(final Minecraft client, final NewWorldPreview preview) {
		WorldPreloadPlatform.SpawnTarget spawn = preview.spawn();
		if (spawn == null || !PlaceholderWorld.active()) return false;
		int renderDistance = Math.max(2, WorldPreloadPlatform.renderDistance(client));
		float[] preservedLook = PlaceholderWorld.currentLook();
		try {
			PlaceholderWorld.uninstall();
			if (installPromotable(spawn, preview.settings, preview.environment(), renderDistance)) {
				target = spawn;
				PlaceholderWorld.applyLook(preservedLook);
				return true;
			}
		} catch (RuntimeException | LinkageError failure) {
			NoLoadingScreen.LOGGER.warn("[preload] could not install the creation preview: {}", failure.toString());
		}
		fallBackFromCreationPreview(preview);
		return false;
	}

	private static void fallBackFromCreationPreview(final NewWorldPreview preview) {
		reset();
		PlaceholderWorld.uninstall();
		NoLoadingScreen.installSingleplayerPlaceholder(preview.settings.registries());
	}

	public static void pump(final Minecraft client) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (readyQueue.isEmpty()) return;
		NewWorldPreview preview = newWorldPreview;
		if (preview != null && stemSettings == null && !installCreationPreview(client, preview)) return;
		if (!PlaceholderWorld.hasPreloadedTerrain()) return;
		try {
			mountReadyChunks(client, preview != null);
		} catch (RuntimeException | LinkageError failure) {
			if (preview == null) throw failure;
			NoLoadingScreen.LOGGER.warn("[preload] could not mount generated terrain: {}", failure.toString());
			fallBackFromCreationPreview(preview);
		}
	}

	private static void mountReadyChunks(final Minecraft client, final boolean creationPreview) {
		if (!PlaceholderWorld.bind()) return;
		try {
			ClientWorld level = client.level;
			ClientPlayNetHandler listener = client.player != null ? client.player.connection : null;
			if (level == null || listener == null || !(listener.getConnection() instanceof PlaceholderConnection)) return;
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
					if (!creationPreview) handoffCache.put(Long.valueOf(key), chunk);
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

	public static boolean tryBeginPromotion(@Nullable final Object loginPacket) {
		if (ReplayCompatibility.isReplayPlaybackActive() || ReplayCompatibility.requiresAuthoritativeChunks()) return false;
		WorldPreloadPlatform.WorldStemSettings settings = stemSettings;
		if (loginPacket == null || settings == null || !PlaceholderWorld.isPromotable()) return false;
		boolean creationPreview = newWorldPreview != null;
		if (creationPreview && !playerChunkMounted) return false;

		ClientWorld candidate = PlaceholderWorld.currentLevel();
		if (candidate == null) return false;
		if (!WorldPreloadPlatform.matchesLoginMetadata(candidate, settings, loginPacket)) {
			return false;
		}

		PreloadMotionState captured = creationPreview ? null : PlaceholderWorld.capturePromotedMotionState();
		if (!creationPreview && captured == null) {
			synchronized (STATE_LOCK) {
				captured = latestClientState;
			}
		}
		if (creationPreview) {
			captureLookBeforeUninstall(PlaceholderWorld.currentLook());
		}

		stopPreviewSession();
		readyQueue.clear();
		handoffCache.clear();
		prefetchKeys = null;
		prefetchRawArray = null;
		prefetchDone = true;

		ClientWorld promoted = PlaceholderWorld.releaseForPromotion();
		if (promoted == null) return false;

		promotedClientState = captured;
		promotedSession = true;
		promotedViewGuardTicks = PROMOTED_VIEW_GUARD_TICKS;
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

	public static ClientWorld consumePromotedLevel(
		final ClientPlayNetHandler realListener,
		final ClientWorld.ClientWorldInfo levelData,
		final int serverChunkRadius
	) {
		ClientWorld promoted = promotingLevel;
		if (promoted == null) {
			throw new IllegalStateException("No promotable ClientWorld pending");
		}
		promotionPendingConsume = false;
		int renderDistance = Math.max(2, WorldPreloadPlatform.renderDistance(Minecraft.getInstance()));
		int targetRadius = Math.max(serverChunkRadius, renderDistance);
		int resizeArg = targetRadius != createdChunkRadius ? targetRadius : 0;
		((PromotableClientWorld) promoted).nls$promote(realListener, levelData, resizeArg);
		return promoted;
	}

	public static boolean isPromotingLevel(@Nullable final ClientWorld candidate) {
		return candidate != null && candidate == promotingLevel;
	}

	public static boolean isPromotedSession() {
		return promotedSession;
	}

	public static boolean keepsPromotedRenderDistance() {
		return promotedSession || promotingLevel != null || promotedViewGuardTicks > 0;
	}

	public static void captureLookBeforeUninstall(@Nullable final float[] look) {
		if (look == null || look.length < 6) return;
		pendingInitialLook = look;
		pendingInitialLookPreserve = true;
	}

	public static void finishPromotion() {
		promotingLevel = null;
		promotionPendingConsume = false;
		stemSettings = null;
		target = null;
		creationPreviewAnchor = null;
		creationAnchorClaimed = false;
	}

	public static void publishClientState(@Nullable final PreloadMotionState state) {
		if (state == null || !state.isFinite()) return;
		synchronized (STATE_LOCK) {
			if (isNewWorldPreview() || serverSyncClaimed || target == null) return;
			latestClientState = state;
		}
	}

	public static void applyServerSync(final MinecraftServer server, final ServerPlayerEntity player) {
		if (!WorldPreloadPlatform.isSingleplayerOwner(server, player)) {
			return;
		}
		PreloadMotionState snap = claimServerSync();
		if (snap == null) {
			WorldPreloadPlatform.SpawnTarget anchor;
			synchronized (STATE_LOCK) {
				anchor = creationAnchorClaimed ? null : creationPreviewAnchor;
				if (anchor != null) creationAnchorClaimed = true;
			}
			if (anchor != null && WorldPreloadPlatform.dimensionId(player.getLevel()).equals(anchor.dimensionId())) {
				WorldPreloadPlatform.applyCreationSpawnAnchor(
					player, anchor.pos().x, anchor.pos().y, anchor.pos().z
				);
			}
			return;
		}
		if (WorldPreloadPlatform.applyServerMotionSync(player, snap, MAX_PRELOAD_TRAVEL_DIST)) {
			serverSyncedX = player.getX();
			serverSyncedY = player.getY();
			serverSyncedZ = player.getZ();
			serverSyncApplied = true;
		}
	}

	private static @Nullable PreloadMotionState claimServerSync() {
		synchronized (STATE_LOCK) {
			if (isNewWorldPreview() || serverSyncClaimed || latestClientState == null) return null;
			serverSyncClaimed = true;
			return latestClientState;
		}
	}

	public static void applyPromotedClientState(@Nullable final ClientPlayerEntity player) {
		PreloadMotionState state = promotedClientState;
		promotedClientState = null;
		if (player == null) return;
		if (state != null) {
			boolean keepPosition = serverSyncApplied;
			WorldPreloadPlatform.applyClientMotionState(player, state, keepPosition, true);
			return;
		}
		WorldPreloadPlatform.SpawnTarget anchor = creationPreviewAnchor;
		if (anchor != null && WorldPreloadPlatform.dimensionId(player).equals(anchor.dimensionId())) {
			WorldPreloadPlatform.applyClientPosition(
				player, anchor.pos().x, anchor.pos().y, anchor.pos().z
			);
		}
		float[] look = pendingInitialLook;
		if (look != null && look.length >= 6) {
			WorldPreloadPlatform.applyClientLook(player, look[0], look[1], look[2], look[3], look[4], look[5]);
		}
	}

	public static void preserveAcrossInitialTeleport(
		@Nullable final ClientPlayerEntity player,
		final double packetX,
		final double packetY,
		final double packetZ,
		final Runnable vanillaHandleMovePlayer
	) {
		boolean preserveMotion = pendingInitialTeleportPreserve && player != null;
		boolean preserveLook = pendingInitialLookPreserve && player != null;
		if (!preserveMotion && !preserveLook) {
			vanillaHandleMovePlayer.run();
			return;
		}
		if (!preserveMotion) {
			pendingInitialLookPreserve = false;
			float[] storedLook = pendingInitialLook;
			pendingInitialLook = null;
			float yRot = Float.isFinite(player.yRot) ? player.yRot : (storedLook != null ? storedLook[0] : 0.0F);
			float xRot = Float.isFinite(player.xRot) ? player.xRot : (storedLook != null ? storedLook[1] : 0.0F);
			float xBob = player.xBob;
			float yBob = player.yBob;
			float xBobO = player.xBobO;
			float yBobO = player.yBobO;
			vanillaHandleMovePlayer.run();
			WorldPreloadPlatform.applyClientLook(player, yRot, xRot, xBob, yBob, xBobO, yBobO);
			return;
		}
		pendingInitialTeleportPreserve = false;
		pendingInitialLookPreserve = false;
		pendingInitialLook = null;
		double dxPacket = packetX - serverSyncedX;
		double dyPacket = packetY - serverSyncedY;
		double dzPacket = packetZ - serverSyncedZ;
		if (dxPacket * dxPacket + dyPacket * dyPacket + dzPacket * dzPacket > TELEPORT_MATCH_SQR) {
			vanillaHandleMovePlayer.run();
			return;
		}

		boolean keepPos = !player.isPassenger();
		PreloadMotionState live = WorldPreloadPlatform.captureClientMotionState(
			player, WorldPreloadPlatform.dimensionId(player), null, null, keepPos
		);
		double dxLive = live.x - serverSyncedX;
		double dyLive = live.y - serverSyncedY;
		double dzLive = live.z - serverSyncedZ;
		boolean keepLivePos = dxLive * dxLive + dyLive * dyLive + dzLive * dzLive <= LIVE_POS_KEEP_SQR;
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
		if (keepPos && keepLivePos) {
			double ddx = live.x - packetX;
			double ddy = live.y - packetY;
			double ddz = live.z - packetZ;
			if (ddx * ddx + ddy * ddy + ddz * ddz > 1.0E-4) {
				pendingLiveAdvance = live;
			}
		}
		vanillaHandleMovePlayer.run();
		WorldPreloadPlatform.applyClientMotionState(player, live, keepPos, false);
	}

	public static boolean consumePendingLiveAdvance(final ServerPlayerEntity player) {
		PreloadMotionState advance = pendingLiveAdvance;
		if (advance == null) return false;
		pendingLiveAdvance = null;
		return WorldPreloadPlatform.isSingleplayerOwner(player)
			&& WorldPreloadPlatform.applyServerMotionSync(player, advance, MAX_PRELOAD_TRAVEL_DIST);
	}

	public static void onUpdateAttributes(@Nullable final ClientPlayerEntity player) {
		if (postPromotionAttributeGuardTicks > 0 && player != null) {
			WorldPreloadPlatform.ensureSprintingModifierAfterAttributes(player);
		}
	}

	public static void tickPostPromotion() {
		if (postPromotionAttributeGuardTicks > 0) {
			postPromotionAttributeGuardTicks--;
		}
		if (promotedViewGuardTicks > 0) {
			promotedViewGuardTicks--;
		}
	}

	public static void endPromotedSession() {
		if (promotedSession) {
			promotedViewGuardTicks = Math.max(promotedViewGuardTicks, PROMOTED_VIEW_GUARD_TICKS);
		}
		promotedSession = false;
		promotedClientState = null;
	}

	public static void prepareHandoff() {
		if (stopPreviewSession()) return;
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
		final ClientPlayNetHandler listener,
		@Nullable final ClientWorld realLevel,
		final int serverChunkRadius
	) {
		if (ReplayCompatibility.isReplayPlaybackActive() || ReplayCompatibility.requiresAuthoritativeChunks()) {
			handoffCache.clear();
			target = null;
			return;
		}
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
			RegistryKey<World> targetDim = currentTarget.dimension();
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

	public static void reset() {
		stopPreviewSession();
		target = null;
		stemSettings = null;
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
		promotedViewGuardTicks = 0;
		pendingLiveAdvance = null;
		pendingInitialLook = null;
		pendingInitialLookPreserve = false;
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
			creationPreviewAnchor = null;
			creationAnchorClaimed = false;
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
