package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jspecify.annotations.Nullable;

/** 单人世界流水线预加载、新建预览、原地晋升与运动交接核心。 */
public final class WorldPreload {
	public static final int MAX_PRELOAD_RADIUS = 4;
	private static final int MAX_MOUNTS_PER_FRAME = 6;
	private static final long FRAME_BUDGET_NS = 4_000_000L;
	private static final double MAX_PRELOAD_TRAVEL_DIST = 64.0;
	private static final double TELEPORT_MATCH_SQR = 0.05 * 0.05;
	// 服务端取走快照后客户端仍可继续移动，允许保留合理距离内的实时位置
	private static final double LIVE_POS_KEEP_SQR = MAX_PRELOAD_TRAVEL_DIST * MAX_PRELOAD_TRAVEL_DIST;

	@FunctionalInterface
	public interface SeedChecker {
		boolean contains(int chunkX, int chunkZ);
	}

	private static final AtomicInteger sessionCounter = new AtomicInteger();
	private static volatile int activeSessionId;
	private static volatile @Nullable NewWorldPreview newWorldPreview;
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
	private static ClientLevel pendingEnvironmentRefresh;
	private static volatile int postPromotionAttributeGuardTicks;
	private static final int PROMOTED_VIEW_GUARD_TICKS = 40;
	private static volatile int promotedViewGuardTicks;

	private static final ConcurrentLinkedQueue<WorldPreloadPlatform.DecodedChunk> readyQueue = new ConcurrentLinkedQueue<>();
	private static final Long2ObjectMap<WorldPreloadPlatform.DecodedChunk> handoffCache = new Long2ObjectOpenHashMap<>();
	private static final LongSet preloadedChunks = new LongOpenHashSet();
	private static final LongSet seededRealChunks = new LongOpenHashSet();
	private static @Nullable ClientLevel retainedLightLevel;
	private static final LongSet retainedLightColumns = new LongOpenHashSet();
	private static final LongSet pendingPromotionLight = new LongOpenHashSet();

	private static long startMs = -1L;
	private static long firstChunkMs = -1L;
	private static int mountedCount;
	private static boolean playerChunkMounted;
	private static boolean injectingPacket;

	// 保护跨线程预览会话、客户端运动快照与服务端同步认领状态
	private static final Object STATE_LOCK = new Object();
	private static @Nullable PreloadMotionState latestClientState;
	private static boolean serverSyncClaimed;
	private static volatile boolean serverSyncApplied;
	private static double serverSyncedX;
	private static double serverSyncedY;
	private static double serverSyncedZ;
	private static volatile @Nullable PreloadMotionState promotedClientState;
	private static volatile @Nullable PreloadMotionState pendingLiveAdvance;
	private static volatile float @Nullable [] pendingInitialLook;
	private static volatile boolean pendingInitialLookPreserve;
	private static volatile WorldPreloadPlatform.@Nullable SpawnTarget creationPreviewAnchor;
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

	// 阶段 1：只读解析旧档出生点，并在后台按出生点优先螺旋预取 .mca 原始字节
	public static void begin(
		final LevelStorageSource.@Nullable LevelStorageAccess access,
		final @Nullable Dynamic<?> levelDataTag
	) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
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
		AtomicReferenceArray<AnvilRegionReader.RawChunk> rawArray = new AtomicReferenceArray<>(spiral.length);
		prefetchKeys = spiral;
		prefetchRawArray = rawArray;
		prefetchDone = false;

		CompletableFuture.runAsync(
			() -> rawPrefetchWorker(sessionId, resolved, spiral, rawArray),
			ClientRuntime.backgroundExecutor()
		);
	}

	public static void beginNewWorld(final @Nullable WorldStem stem) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		reset();
		if (stem == null) return;
		try {
			WorldPreloadPlatform.WorldStemSettings settings = WorldPreloadPlatform.extractWorldStemSettings(stem, Level.OVERWORLD);
			if (settings == null) return;
			startMs = ClientRuntime.millis();
			int radius = preloadRadius(WorldPreloadPlatform.renderDistance(Minecraft.getInstance()));
			newWorldPreview = new NewWorldPreview(activeSessionId, WorldPreloadPlatform.worldDataOf(stem), settings, radius);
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

	// 在集成服务端线程观察新建世界出生区并采集就绪区块快照
	public static void observeNewWorld(final MinecraftServer server) {
		NewWorldPreview preview = newWorldPreview;
		if (preview == null || !preview.isObserving() || !WorldPreloadPlatform.isIntegratedServer(server)
			|| preview.worldData != server.getWorldData() || !server.isSameThread()) return;
		try {
			ServerLevel overworld = server.overworld();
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

	// 入队前在锁内校验会话号，丢弃过期会话产生的区块快照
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
			// 标记预取结束并唤醒阻塞等待的解码线程
			if (activeSessionId == sessionId) {
				prefetchDone = true;
			}
			synchronized (PREFETCH_SIGNAL) {
				PREFETCH_SIGNAL.notifyAll();
			}
		}
	}

	// 阶段 2：WorldStem 就绪后安装可晋升占位世界并启动后台解码线程
	public static boolean tryInstallFromWorldStem(final @Nullable WorldStem stem) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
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
		int preloadRad = preloadRadius(renderDistance);
		WorldPreloadPlatform.WorldEnvironment env = WorldPreloadPlatform.readEnvironment(
			currentTarget.access(), settings.registries()
		);

		if (!installPromotable(client, currentTarget, settings, env, renderDistance)) return false;

		if (!workerStarted) {
			workerStarted = true;
			NoLoadingScreen.LOGGER.info(
				"[preload] started promotable target={} chunk={},{} renderDistance={} preloadRadius={}",
				currentTarget.dimensionId(),
				currentTarget.chunkX(),
				currentTarget.chunkZ(),
				renderDistance,
				preloadRad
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
			rawArray = new AtomicReferenceArray<>(spiral.length);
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
			if (decoded != null) {
				synchronized (STATE_LOCK) {
					if (activeSessionId == sessionId) readyQueue.add(decoded);
				}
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

	private static boolean installPromotable(
		final Minecraft client, final WorldPreloadPlatform.SpawnTarget spawn,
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
			Math.max(2, WorldPreloadPlatform.simulationDistance(client)),
			spawn.gameType(),
			spawn.mayFly(),
			spawn.flying(),
			spawn.movementAllowed(),
			env
		)) {
			return false;
		}

		stemSettings = settings;
		environment = env;
		createdChunkRadius = renderDistance;
		return true;
	}

	private static boolean installCreationPreview(final Minecraft client, final NewWorldPreview preview) {
		WorldPreloadPlatform.SpawnTarget spawn = preview.spawn();
		if (spawn == null || !PlaceholderWorld.active() || NoLoadingScreen.hasActivePlayProtocol(client)) return false;
		int renderDistance = Math.max(2, WorldPreloadPlatform.renderDistance(client));
		float[] preservedLook = PlaceholderWorld.currentLook();
		try {
			NoLoadingScreen.restoreCreationFallback();
			PlaceholderWorld.uninstall();
			if (installPromotable(client, spawn, preview.settings, preview.environment(), renderDistance)) {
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
		NoLoadingScreen.restoreCreationFallback();
		NoLoadingScreen.installSingleplayerPlaceholder(preview.settings.registries());
	}

	// 客户端每帧泵入预解码区块，按时间预算与数量上限挂载避免卡帧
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
			ClientLevel level = client.level;
			ClientPacketListener listener = client.player != null ? client.player.connection : null;
			if (level == null || listener == null || !(listener.getConnection() instanceof PlaceholderConnection)) return;
			WorldPreloadPlatform.SpawnTarget currentTarget = target;
			long deadline = System.nanoTime() + FRAME_BUDGET_NS;
			int mountedThisFrame = 0;
			boolean mountedSpawn = false;
			while (mountedThisFrame < MAX_MOUNTS_PER_FRAME) {
				if (mountedThisFrame > 0 && System.nanoTime() >= deadline) break;
				WorldPreloadPlatform.DecodedChunk chunk = readyQueue.poll();
				if (chunk == null) break;
				if (WorldPreloadPlatform.mountChunk(listener, level, chunk, true)) {
					long key = AnvilRegionReader.packKey(chunk.chunkX(), chunk.chunkZ());
					preloadedChunks.add(key);
					if (!creationPreview) handoffCache.put(key, chunk);
					mountedCount++;
					mountedThisFrame++;
					if (firstChunkMs < 0L && startMs >= 0L) {
						firstChunkMs = ClientRuntime.millis() - startMs;
					}
					if (currentTarget != null
						&& !playerChunkMounted
						&& chunk.chunkX() == currentTarget.chunkX()
						&& chunk.chunkZ() == currentTarget.chunkZ()) {
						mountedSpawn = true;
					}
				}
			}
			if (mountedThisFrame > 0) {
				WorldPreloadPlatform.flushLightUpdates(level);
				if (mountedSpawn) {
					SceneRenderer.resetEnvironmentProbe(client, level);
					SceneRenderer.prepareView(client);
					playerChunkMounted = true;
				}
			}
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	// 校验登录包元数据一致后剥离预加载 ClientLevel 供原地晋升
	public static boolean tryBeginPromotion(final @Nullable Object loginPacket) {
		if (ReplayCompatibility.isReplayPlaybackActive() || ReplayCompatibility.requiresAuthoritativeChunks()) return false;
		WorldPreloadPlatform.WorldStemSettings settings = stemSettings;
		if (loginPacket == null || settings == null || !PlaceholderWorld.isPromotable()) return false;
		boolean creationPreview = newWorldPreview != null;
		if (creationPreview && !playerChunkMounted) return false;

		ClientLevel candidate = PlaceholderWorld.currentLevel();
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

		ClientLevel promoted = PlaceholderWorld.releaseForPromotion();
		if (promoted == null) return false;

		promotedClientState = captured;
		promotedSession = true;
		promotedViewGuardTicks = PROMOTED_VIEW_GUARD_TICKS;
		pendingInitialTeleportPreserve = serverSyncApplied;
		postPromotionAttributeGuardTicks = 4;

		seededRealChunks.clear();
		seededRealChunks.addAll(preloadedChunks);
		clearPromotionLight();
		retainedLightLevel = promoted;
		retainedLightColumns.addAll(preloadedChunks);
		preloadedChunks.clear();
		promotingLevel = promoted;
		promotionPendingConsume = true;

		long totalMs = startMs >= 0L ? ClientRuntime.millis() - startMs : -1L;
		NoLoadingScreen.LOGGER.info(
			"[preload] promoting in-place level mountedChunks={} firstChunk={}ms total={}ms playerChunk={}",
			mountedCount, firstChunkMs, totalMs, playerChunkMounted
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
		WorldPreloadPlatform.seedConnectionClock(
			realListener, realListener.registryAccess(), environment, levelData.getGameTime()
		);
		((PromotableClientLevel) promoted).nls$promote(realListener, levelData, resizeArg, simDist);
		pendingEnvironmentRefresh = promoted;
		return promoted;
	}

	public static void refreshPromotedEnvironment(final Minecraft client) {
		ClientLevel level = pendingEnvironmentRefresh;
		if (level == null || client.level != level || PlaceholderWorld.active()) return;
		pendingEnvironmentRefresh = null;
		SceneRenderer.resetEnvironmentProbe(client, level);
		SceneRenderer.prepareView(client);
	}

	public static boolean isPromotingLevel(final @Nullable ClientLevel candidate) {
		return candidate != null && candidate == promotingLevel;
	}

	public static @Nullable ClientLevel promotingLevel() {
		return promotingLevel;
	}

	public static boolean isPromotedSession() {
		return promotedSession;
	}

	public static boolean keepsPromotedRenderDistance() {
		return promotedSession || promotingLevel != null || promotedViewGuardTicks > 0;
	}

	public static void captureLookBeforeUninstall(final float @Nullable [] look) {
		if (look == null || look.length < 6) return;
		pendingInitialLook = look;
		pendingInitialLookPreserve = true;
	}

	public static void finishPromotion() {
		promotingLevel = null;
		promotionPendingConsume = false;
		stemSettings = null;
		environment = null;
		target = null;
		creationPreviewAnchor = null;
		creationAnchorClaimed = false;
	}

	public static void publishClientState(final @Nullable PreloadMotionState state) {
		if (state == null || !state.isFinite()) return;
		synchronized (STATE_LOCK) {
			if (isNewWorldPreview() || serverSyncClaimed || target == null) return;
			latestClientState = state;
		}
	}

	// 服务端线程在登录包发送前认领并同步占位期位移或新建预览出生锚点
	public static void applyServerSync(final MinecraftServer server, final ServerPlayer player) {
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
			if (anchor != null && WorldPreloadPlatform.dimensionId(player).equals(anchor.dimensionId())) {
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

	public static void applyPromotedClientState(final @Nullable LocalPlayer player) {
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

	// 拦截首次服务端传送包，保持视角连贯并在合理距离内保留实时位移
	public static void preserveAcrossInitialTeleport(
		final @Nullable LocalPlayer player,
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
			float yRot = Float.isFinite(player.getYRot()) ? player.getYRot() : (storedLook != null ? storedLook[0] : 0.0F);
			float xRot = Float.isFinite(player.getXRot()) ? player.getXRot() : (storedLook != null ? storedLook[1] : 0.0F);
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
		if (ClientDiagnostics.ENABLED) ClientDiagnostics.event("initial-teleport", "packet=" + packetX + "," + packetY + "," + packetZ
			+ " snapshot=" + serverSyncedX + "," + serverSyncedY + "," + serverSyncedZ
			+ " live=" + player.getX() + "," + player.getY() + "," + player.getZ());
		double dxPacket = packetX - serverSyncedX;
		double dyPacket = packetY - serverSyncedY;
		double dzPacket = packetZ - serverSyncedZ;
		if (dxPacket * dxPacket + dyPacket * dyPacket + dzPacket * dzPacket > TELEPORT_MATCH_SQR) {
			ClientDiagnostics.event("initial-teleport", "serverAdjusted=true preserve=false");
			// 服务端或其他模组已改写出生位置，服从权威传送包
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

	public static boolean consumePendingLiveAdvance(final ServerPlayer player) {
		PreloadMotionState advance = pendingLiveAdvance;
		if (advance == null) return false;
		pendingLiveAdvance = null;
		return WorldPreloadPlatform.isSingleplayerOwner(player)
			&& WorldPreloadPlatform.applyServerMotionSync(player, advance, MAX_PRELOAD_TRAVEL_DIST);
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
			handoffCache.put(AnvilRegionReader.packKey(chunk.chunkX(), chunk.chunkZ()), chunk);
		}
		prefetchKeys = null;
		prefetchRawArray = null;
		prefetchDone = true;
		if (workerStarted || mountedCount > 0 || !handoffCache.isEmpty()) {
			long totalMs = startMs >= 0L ? ClientRuntime.millis() - startMs : -1L;
			NoLoadingScreen.LOGGER.info(
				"[preload] mountedChunks={} cachedForHandoff={} firstChunk={}ms total={}ms playerChunk={}",
				mountedCount, handoffCache.size(), firstChunkMs, totalMs, playerChunkMounted
			);
		}
	}

	// 未走原地晋升时，将缓存区块播种到真实世界并在 finally 清空缓存
	public static void seedRealLevel(
		final Minecraft client,
		final ClientPacketListener listener,
		final @Nullable ClientLevel realLevel,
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
					seededRealChunks.add(AnvilRegionReader.packKey(chunk.chunkX(), chunk.chunkZ()));
				}
			}
			if (!seededRealChunks.isEmpty()) {
				WorldPreloadPlatform.flushLightUpdates(realLevel);
				SceneRenderer.resetEnvironmentProbe(client, realLevel);
				NoLoadingScreen.LOGGER.info("[preload] seededRealChunks={}", seededRealChunks.size());
			}
		} finally {
			handoffCache.clear();
			target = null;
		}
	}

	public static void onAuthoritativeChunk(final int chunkX, final int chunkZ) {
		seededRealChunks.remove(AnvilRegionReader.packKey(chunkX, chunkZ));
	}

	public static boolean isUnverifiedSeed(final int chunkX, final int chunkZ) {
		return !seededRealChunks.isEmpty() && seededRealChunks.contains(AnvilRegionReader.packKey(chunkX, chunkZ));
	}

	public static boolean isUnverifiedSeed(final ChunkPos pos) {
		return WorldPreloadPlatform.isUnverifiedSeed(pos, WorldPreload::isUnverifiedSeed);
	}

	public static boolean touchesRetainedLight(final ClientLevel level, final int x, final int z) {
		if (level != retainedLightLevel) return false;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				if (retainedLightColumns.contains(AnvilRegionReader.packKey(x + dx, z + dz))) return true;
			}
		}
		return false;
	}

	public static void recordPromotionLight(final int x, final int z, final int minY, final BitSet data, final BitSet empty) {
		for (int index = data.nextSetBit(0); index >= 0; index = data.nextSetBit(index + 1)) {
			pendingPromotionLight.add(SectionPos.asLong(x, minY + index, z));
		}
		for (int index = empty.nextSetBit(0); index >= 0; index = empty.nextSetBit(index + 1)) {
			pendingPromotionLight.add(SectionPos.asLong(x, minY + index, z));
		}
	}

	public static boolean hasPendingPromotionLight(final ClientLevel level) {
		return level == retainedLightLevel && !pendingPromotionLight.isEmpty();
	}

	public static void dirtyCommittedPromotionLight(final ClientLevel level) {
		if (!hasPendingPromotionLight(level)) return;
		var it = pendingPromotionLight.iterator();
		while (it.hasNext()) {
			long packed = it.nextLong();
			level.setSectionDirtyWithNeighbors(SectionPos.x(packed), SectionPos.y(packed), SectionPos.z(packed));
		}
		pendingPromotionLight.clear();
	}

	public static void forgetPromotionLight(final ClientLevel level, final int x, final int z) {
		if (level != retainedLightLevel) return;
		retainedLightColumns.remove(AnvilRegionReader.packKey(x, z));
		pendingPromotionLight.removeIf((long packed) -> SectionPos.x(packed) == x && SectionPos.z(packed) == z);
		if (retainedLightColumns.isEmpty()) clearPromotionLight();
	}

	public static void clearPromotionLightUnless(final @Nullable ClientLevel incoming) {
		if (retainedLightLevel != incoming) clearPromotionLight();
	}

	private static void clearPromotionLight() {
		retainedLightLevel = null;
		retainedLightColumns.clear();
		pendingPromotionLight.clear();
	}

	// 递增会话号并清空全部后台队列、晋升状态与同步锁内快照
	public static void reset() {
		clearPromotionLight();
		stopPreviewSession();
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
		pendingEnvironmentRefresh = null;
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
