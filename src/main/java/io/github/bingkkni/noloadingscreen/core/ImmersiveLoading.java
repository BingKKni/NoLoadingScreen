package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ImmersivePlatform;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Coordinates genuine seven-stage singleplayer world arrival without post-build masking,
 * artificial timers, duplicate full-world rebuilds, or third-party scheduler intrusion.
 */
public final class ImmersiveLoading {
	public enum ChunkDecodeMode {
		NORMAL,
		AIR_SHELL_WITH_BIOMES,
		STRIP_DECORATIONS
	}

	private static final class DeferredBlock {
		final BlockPos pos;
		final BlockState state;

		DeferredBlock(final BlockPos pos, final BlockState state) {
			this.pos = pos;
			this.state = state;
		}
	}

	private static final class QueuedPacket {
		final PacketListener listener;
		final Packet<?> packet;

		QueuedPacket(final PacketListener listener, final Packet<?> packet) {
			this.listener = listener;
			this.packet = packet;
		}

		@SuppressWarnings({"unchecked", "rawtypes"})
		void replay() {
			((Packet) this.packet).handle(this.listener);
		}
	}

	private static ImmersiveStage stage = ImmersiveStage.INACTIVE;
	private static ChunkDecodeMode chunkDecodeMode = ChunkDecodeMode.NORMAL;
	private static boolean replayingPackets;
	private static boolean decodingBiomes;

	private static long sessionStartMs = -1L;
	private static final long[] stageEnteredMs = new long[8];

	private static boolean stage1FrameRendered;
	private static boolean stage3FrameRendered;
	private static boolean stage5FrameRendered;
	private static boolean stage6FrameRendered;
	private static boolean stage7FrameRendered;

	private static boolean playerPositionReceived;
	private static int spawnChunkX;
	private static int spawnChunkZ;

	private static int farChunksLoaded;
	private static int stage5RenderedFarSections;
	private static int nearChunksReplayed;
	private static int restoredDecorations;

	private static final ImmersiveChunkQueue<QueuedPacket, DeferredBlock> chunks =
		new ImmersiveChunkQueue<QueuedPacket, DeferredBlock>(block -> block.pos.getY() >> 4);
	private static ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> decodingChunk;
	private static final Set<Long> stage7DirtySections = new HashSet<Long>();
	private static final Set<Integer> deferredEntityIds = new HashSet<Integer>();
	private static final Deque<QueuedPacket> deferredEntityAndParticlePackets = new ArrayDeque<QueuedPacket>();

	private ImmersiveLoading() {}

	public static void beginSession() {
		clearState();
		sessionStartMs = ClientRuntime.millis();
		transitionTo(ImmersiveStage.STAGE_1_BLACK_VOID);
	}

	public static void reset() {
		clearState();
	}

	private static void clearState() {
		stage = ImmersiveStage.INACTIVE;
		chunkDecodeMode = ChunkDecodeMode.NORMAL;
		replayingPackets = false;
		decodingBiomes = false;
		sessionStartMs = -1L;
		for (int i = 0; i < stageEnteredMs.length; i++) stageEnteredMs[i] = -1L;
		stage1FrameRendered = false;
		stage3FrameRendered = false;
		stage5FrameRendered = false;
		stage6FrameRendered = false;
		stage7FrameRendered = false;
		playerPositionReceived = false;
		spawnChunkX = 0;
		spawnChunkZ = 0;
		farChunksLoaded = 0;
		stage5RenderedFarSections = 0;
		nearChunksReplayed = 0;
		restoredDecorations = 0;
		chunks.clear();
		decodingChunk = null;
		stage7DirtySections.clear();
		deferredEntityIds.clear();
		deferredEntityAndParticlePackets.clear();
	}

	public static boolean active() {
		return stage != ImmersiveStage.INACTIVE;
	}

	public static ImmersiveStage stage() {
		return stage;
	}

	public static ChunkDecodeMode chunkDecodeMode() {
		return chunkDecodeMode;
	}

	/** Stages 1-3 clear the framebuffer to pure black. */
	public static boolean forcesBlackClear() {
		return active() && stage.order() <= ImmersiveStage.STAGE_3_SKY.order();
	}

	/** Stage 1 suppresses clouds; Stage 2+ enables genuine cloud mesh building and rendering. */
	public static boolean allowsCloudsPass() {
		return !active() || stage.order() >= ImmersiveStage.STAGE_2_CLOUDS.order();
	}

	/** Stages 1-2 suppress sky; Stage 3+ enables sky rendering. */
	public static boolean allowsSkyPass() {
		return !active() || stage.order() >= ImmersiveStage.STAGE_3_SKY.order();
	}

	/** Stage 3 renders celestial sky without the uncached Plains fallback sky tint. */
	public static boolean masksBiomeSkyColor() {
		return stage == ImmersiveStage.STAGE_3_SKY;
	}

	/** Ambient block/biome ticks stay paused until Stage 7 attaches particles and decorations. */
	public static boolean suppressesAmbientParticles() {
		return active() && stage.order() < ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order();
	}

	/** Keeps the local player renderable even before Stage 6 compiles the spawn chunk section. */
	public static boolean showsLocalPlayerWithoutTerrain(final LocalPlayer candidate) {
		return active() && candidate != null && candidate == Minecraft.getInstance().player;
	}

	/** Blocks premature movement and client-loaded packets until Stage 7 collision is ready. */
	public static boolean blocksOutgoingPacket(final Packet<?> packet) {
		return active() && ImmersivePlatform.isBlockedOutgoingPacket(packet);
	}

	public static void onPlayerPosition(final LocalPlayer player) {
		if (!active() || player == null) return;
		spawnChunkX = player.getBlockX() >> 4;
		spawnChunkZ = player.getBlockZ() >> 4;
		playerPositionReceived = true;
		stage5FrameRendered = false;
		stage6FrameRendered = false;
		stage7FrameRendered = false;
		admitPendingChunks(Minecraft.getInstance());
	}

	public static int nearRadius(final Minecraft client) {
		int viewDistance = Math.max(2, client.options.getEffectiveRenderDistance());
		return Math.max(0, Math.min(2, viewDistance - 2));
	}

	private static boolean isNearChunk(final Minecraft client, final int chunkX, final int chunkZ) {
		int radius = nearRadius(client);
		int dx = Math.abs(chunkX - spawnChunkX);
		int dz = Math.abs(chunkZ - spawnChunkZ);
		return Math.max(dx, dz) <= radius;
	}

	/** Installs biome shells, admits staged terrain, and retains dependent updates until attachment. */
	public static boolean interceptClientboundPacket(final Packet<?> packet, final PacketListener listener) {
		if (!active() || replayingPackets) return false;
		Minecraft client = Minecraft.getInstance();
		if (client == null || !client.isSameThread()) return false;

		long unloadedChunk = ImmersivePlatform.chunkPosOfUnloadPacket(packet);
		if (unloadedChunk != ImmersivePlatform.NO_CHUNK) {
			chunks.unload(unloadedChunk);
			return false;
		}
		long chunkKey = ImmersivePlatform.chunkPosOfChunkPacket(packet);
		if (chunkKey != ImmersivePlatform.NO_CHUNK) {
			return handleIncomingChunkPacket(client, chunkKey, packet, listener);
		}
		if (stage.order() < ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order()) {
			long lightChunk = ImmersivePlatform.chunkPosOfLightUpdate(packet);
			if (lightChunk != ImmersivePlatform.NO_CHUNK && chunks.deferChunkUpdate(
				lightChunk, new QueuedPacket(listener, packet)
			)) return true;
			long updatedChunk = ImmersivePlatform.chunkPosOfBlockUpdate(packet);
			if (updatedChunk != ImmersivePlatform.NO_CHUNK && chunks.deferUpdate(
				updatedChunk, ImmersivePlatform.sectionOfBlockUpdate(packet), new QueuedPacket(listener, packet)
			)) return true;
		}

		if (stage.order() < ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order()) {
			LocalPlayer player = client.player;
			ClientLevel level = client.level;
			int localId = player != null ? player.getId() : Integer.MIN_VALUE;
			int spawnedId = ImmersivePlatform.spawnedNonLocalEntityId(packet, localId);
			if (spawnedId >= 0) {
				deferredEntityIds.add(Integer.valueOf(spawnedId));
				deferredEntityAndParticlePackets.addLast(new QueuedPacket(listener, packet));
				return true;
			}
			if (level != null && ImmersivePlatform.referencesDeferredEntityOrParticles(packet, deferredEntityIds, level)) {
				deferredEntityAndParticlePackets.addLast(new QueuedPacket(listener, packet));
				return true;
			}
		}
		return false;
	}

	private static boolean handleIncomingChunkPacket(
		final Minecraft client, final long chunkKey, final Packet<?> packet, final PacketListener listener
	) {
		QueuedPacket queued = new QueuedPacket(listener, packet);
		ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> state = chunks.snapshot(
			chunkKey, queued, ImmersivePlatform.chunkReplacementSections(packet), ImmersivePlatform.isFullChunkPacket(packet)
		);
		boolean near = isNearChunk(client, ImmersivePlatform.unpackChunkX(chunkKey), ImmersivePlatform.unpackChunkZ(chunkKey));
		if (state.canAdmit(stage.order(), playerPositionReceived, near)) {
			admitChunk(state, near);
			flushChunkUpdates(false);
		} else {
			replayChunk(queued, state, ChunkDecodeMode.AIR_SHELL_WITH_BIOMES);
		}
		return true;
	}

	private static void replayChunk(
		final QueuedPacket packet, final ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> state,
		final ChunkDecodeMode mode
	) {
		boolean previousReplay = replayingPackets;
		ChunkDecodeMode previousMode = chunkDecodeMode;
		ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> previousChunk = decodingChunk;
		replayingPackets = true;
		chunkDecodeMode = mode;
		decodingChunk = state;
		boolean previousBiomes = decodingBiomes;
		decodingBiomes = ImmersivePlatform.isFullChunkPacket(packet.packet);
		try {
			packet.replay();
		} finally {
			decodingChunk = previousChunk;
			decodingBiomes = previousBiomes;
			chunkDecodeMode = previousMode;
			replayingPackets = previousReplay;
		}
	}

	/** Runs inside vanilla decode, before any chunk mesh can be scheduled. */
	public static void onChunkDecoded(final LevelChunk chunk) {
		if (!active()) return;
		if (decodingChunk != null && decodingBiomes) decodingChunk.biomesReady = true;
		if (chunkDecodeMode == ChunkDecodeMode.AIR_SHELL_WITH_BIOMES) {
			ImmersivePlatform.clearSectionsToAirKeepBiomes(chunk);
		} else if (chunkDecodeMode == ChunkDecodeMode.STRIP_DECORATIONS && decodingChunk != null) {
			ImmersivePlatform.stripDecorationsFromChunk(chunk, (pos, state) ->
				decodingChunk.decorations.add(new DeferredBlock(pos, state))
			);
		}
	}

	public static boolean suppressesChunkBlockEntities() {
		return active() && chunkDecodeMode == ChunkDecodeMode.AIR_SHELL_WITH_BIOMES;
	}

	public static boolean shouldSkipDecoratedBlockEntity(final BlockPos pos) {
		if (!active() || chunkDecodeMode != ChunkDecodeMode.STRIP_DECORATIONS) return false;
		if (decodingChunk == null) return false;
		for (DeferredBlock block : decodingChunk.decorations) {
			if (block.pos.equals(pos)) return true;
		}
		return false;
	}

	/** Advances render-coupled stages right after a world frame finishes executing its GPU passes. */
	public static void onWorldFrameRendered() {
		if (!active() || replayingPackets) return;
		Minecraft client = Minecraft.getInstance();
		if (PlaceholderWorld.active()) {
			if (stage == ImmersiveStage.STAGE_1_BLACK_VOID) {
				stage1FrameRendered = true;
			}
			return;
		}
		if (client.level == null || client.player == null) return;

		switch (stage) {
			case STAGE_1_BLACK_VOID:
				stage1FrameRendered = true;
				advanceIfReady(client);
				break;
			case STAGE_2_CLOUDS:
				// Cloud pass (if enabled by options & dimension) just built and uploaded on this frame.
				ImmersivePlatform.ensureSkyReady(client);
				transitionTo(ImmersiveStage.STAGE_3_SKY);
				break;
			case STAGE_3_SKY:
				stage3FrameRendered = true;
				advanceIfReady(client);
				break;
			case STAGE_4_BIOME_SKY_COLOR:
				if (!spawnBiomesReady()) break;
				transitionTo(ImmersiveStage.STAGE_5_FAR_CHUNKS);
				admitPendingChunks(client);
				break;
			case STAGE_5_FAR_CHUNKS:
				stage5FrameRendered = true;
				advanceIfReady(client);
				break;
			case STAGE_6_NEAR_TERRAIN:
				stage6FrameRendered = true;
				advanceIfReady(client);
				break;
			case STAGE_7_DECORATIONS_AND_ENTITIES:
				stage7FrameRendered = true;
				advanceIfReady(client);
				break;
			default:
				break;
		}
	}

	public static void tick() {
		if (!active() || replayingPackets) return;
		Minecraft client = Minecraft.getInstance();
		if (PlaceholderWorld.active() || client.level == null || client.player == null) return;
		advanceIfReady(client);
	}

	private static void advanceIfReady(final Minecraft client) {
		ClientLevel level = client.level;
		LocalPlayer player = client.player;
		if (level == null || player == null) return;
		admitPendingChunks(client);

		if (stage == ImmersiveStage.STAGE_1_BLACK_VOID) {
			if (stage1FrameRendered && playerPositionReceived) {
				transitionTo(ImmersiveStage.STAGE_2_CLOUDS);
			}
			return;
		}

		if (stage == ImmersiveStage.STAGE_3_SKY) {
			if (stage3FrameRendered && spawnBiomesReady()) {
				ImmersivePlatform.resetSkyColorProbe(client, level);
				transitionTo(ImmersiveStage.STAGE_4_BIOME_SKY_COLOR);
			}
			return;
		}

		if (stage == ImmersiveStage.STAGE_5_FAR_CHUNKS) {
			if (!stage5FrameRendered) return;
			int renderedFarSections = ImmersivePlatform.countRenderedSections(client);
			boolean queueIdle = ImmersivePlatform.hasRenderedAllSections(client);
			// Observe real far admission; an empty first ring needs no visible mesh or batch timer.
			long spawnKey = ImmersivePlatform.packChunk(spawnChunkX, spawnChunkZ);
			if (chunks.get(spawnKey) != null && chunks.farTerrainReady(
				spawnChunkX, spawnChunkZ, nearRadius(client), renderedFarSections, queueIdle
			)) {
				stage5RenderedFarSections = renderedFarSections;
				transitionTo(ImmersiveStage.STAGE_6_NEAR_TERRAIN);
				admitPendingChunks(client);
			}
			return;
		}

		if (stage == ImmersiveStage.STAGE_6_NEAR_TERRAIN) {
			if (!stage6FrameRendered || !spawnTerrainReady()) return;
			if (LevelAccess.hasChunk(level, player.chunkPosition())
				&& ImmersivePlatform.hasRenderedAllSections(client)) {
				transitionTo(ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES);
				applyStage7Attachments(level);
			}
			return;
		}

		if (stage == ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES) {
			if (!deferredEntityAndParticlePackets.isEmpty()) {
				flushDeferredPackets();
			}
			if (!stage7FrameRendered || !spawnTerrainReady()) return;
			if (LevelAccess.hasChunk(level, player.chunkPosition())
				&& ImmersivePlatform.hasRenderedAllSections(client)) {
				completeSession(player);
			}
		}
	}

	private static boolean spawnBiomesReady() {
		ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> spawn =
			chunks.get(ImmersivePlatform.packChunk(spawnChunkX, spawnChunkZ));
		return playerPositionReceived && spawn != null && spawn.biomesReady;
	}

	private static boolean spawnTerrainReady() {
		ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> spawn =
			chunks.get(ImmersivePlatform.packChunk(spawnChunkX, spawnChunkZ));
		return playerPositionReceived && spawn != null && spawn.admitted && spawn.pending.isEmpty();
	}

	private static void admitPendingChunks(final Minecraft client) {
		for (ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> state : chunks.chunks()) {
			if (state.pending.isEmpty()) continue;
			boolean near = isNearChunk(client, ImmersivePlatform.unpackChunkX(state.key), ImmersivePlatform.unpackChunkZ(state.key));
			if (state.canAdmit(stage.order(), playerPositionReceived, near)) admitChunk(state, near);
		}
		flushChunkUpdates(false);
	}

	private static void admitChunk(final ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> state, final boolean near) {
		if (!state.admitted) state.nearTerrain = near;
		boolean strip = state.nearTerrain && stage.order() < ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order();
		List<ImmersiveChunkQueue.Snapshot<QueuedPacket>> snapshots = new ArrayList<>(state.pending);
		state.pending.clear();
		for (ImmersiveChunkQueue.Snapshot<QueuedPacket> snapshot : snapshots) {
			chunks.clearDecorations(state, snapshot.sections);
			replayChunk(snapshot.packet, state, strip ? ChunkDecodeMode.STRIP_DECORATIONS : ChunkDecodeMode.NORMAL);
		}
		if (!state.admitted) {
			if (state.nearTerrain) nearChunksReplayed++;
			else farChunksLoaded++;
		}
		state.admitted = true;
		stage5FrameRendered = false;
		stage6FrameRendered = false;
		stage7FrameRendered = false;
	}

	private static void flushChunkUpdates(final boolean attachments) {
		boolean previousReplay = replayingPackets;
		replayingPackets = true;
		try {
			chunks.flushUpdates(state -> state.admitted && (attachments || !state.nearTerrain), QueuedPacket::replay);
		} finally {
			replayingPackets = previousReplay;
		}
	}

	private static void applyStage7Attachments(final ClientLevel level) {
		for (ImmersiveChunkQueue.Chunk<QueuedPacket, DeferredBlock> state : chunks.chunks()) {
			state.decorations.sort((a, b) -> Integer.compare(a.pos.getY(), b.pos.getY()));
			for (DeferredBlock entry : state.decorations) {
				stage7DirtySections.add(Long.valueOf(SectionPos.asLong(entry.pos)));
				ImmersivePlatform.applyDeferredBlock(level, entry.pos, entry.state);
			}
			restoredDecorations += state.decorations.size();
			state.decorations.clear();
		}
		flushChunkUpdates(true);
		flushDeferredPackets();
	}

	private static void flushDeferredPackets() {
		if (deferredEntityAndParticlePackets.isEmpty()) return;
		boolean previousReplay = replayingPackets;
		replayingPackets = true;
		try {
			while (!deferredEntityAndParticlePackets.isEmpty()) {
				QueuedPacket queued = deferredEntityAndParticlePackets.pollFirst();
				if (queued != null) queued.replay();
			}
		} finally {
			replayingPackets = previousReplay;
		}
	}

	private static void transitionTo(final ImmersiveStage next) {
		stage = next;
		long elapsed = sessionStartMs >= 0L ? ClientRuntime.millis() - sessionStartMs : 0L;
		if (next.order() >= 1 && next.order() < stageEnteredMs.length) {
			stageEnteredMs[next.order()] = elapsed;
		}
		NoLoadingScreen.markTimeline("Immersive stage " + next.order() + " (" + next.label() + ")");
	}

	private static void completeSession(final LocalPlayer player) {
		long doneMs = sessionStartMs >= 0L ? ClientRuntime.millis() - sessionStartMs : 0L;
		int nearR = nearRadius(Minecraft.getInstance());
		int blocksCount = restoredDecorations;
		int dirtySections = stage7DirtySections.size();
		int entitiesCount = deferredEntityIds.size();
		NoLoadingScreen.LOGGER.info(
			"[immersive] stages=1:{}ms,2:{}ms,3:{}ms,4:{}ms,5:{}ms,6:{}ms,7:{}ms,done:{}ms nearRadius={} farChunks={} farVisibleSections={} nearChunks={} deferredBlocks={} stage7DirtySections={} deferredEntities={}",
			Long.valueOf(stageEnteredMs[1]),
			Long.valueOf(stageEnteredMs[2]),
			Long.valueOf(stageEnteredMs[3]),
			Long.valueOf(stageEnteredMs[4]),
			Long.valueOf(stageEnteredMs[5]),
			Long.valueOf(stageEnteredMs[6]),
			Long.valueOf(stageEnteredMs[7]),
			Long.valueOf(doneMs),
			Integer.valueOf(nearR),
			Integer.valueOf(farChunksLoaded),
			Integer.valueOf(stage5RenderedFarSections),
			Integer.valueOf(nearChunksReplayed),
			Integer.valueOf(blocksCount),
			Integer.valueOf(dirtySections),
			Integer.valueOf(entitiesCount)
		);
		clearState();
		NoLoadingScreen.onImmersiveCompleted(player);
	}
}
