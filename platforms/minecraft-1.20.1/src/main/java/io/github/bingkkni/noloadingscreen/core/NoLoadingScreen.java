package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.mixin.ConnectScreenAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PendingConnectionAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import io.netty.channel.ChannelFuture;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;
import com.mojang.serialization.Dynamic;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Coordinates singleplayer loading scenes, world preloading, and pre-1.20.2 multiplayer continuity. */
public final class NoLoadingScreen {
	public static final String MOD_ID = "noloadingscreen";
	public static final Logger LOGGER = LoggerFactory.getLogger("NoLoadingScreen");

	private static LoadingScenario activeScenario = LoadingScenario.NONE;

	private static long loadStartMs = -1L;
	private static boolean gateReleased;

	private static boolean holdActive;
	private static @Nullable LocalPlayer heldPlayer;
	private static Vec3 holdPos = Vec3.ZERO;

	/** True while the current remote connection is still completing its initial world entry. */
	private static boolean initialRemoteJoin;

	/** True after the current remote connection has completed its initial world entry. */
	private static boolean remoteWorldJoined;

	private static @Nullable LocalPlayer incomingPlayer;
	private static @Nullable ClientLevel incomingLevel;
	private static boolean positionAccepted;
	private static @Nullable ReceivingLevelScreen receivingScreen;

	private static long timelineStart = -1L;
	private static long timelineLast = -1L;

	private static @Nullable StoringChunkProgressListener overlayListener;
	private static boolean waitingForTerrain;
	private static boolean levelReadySeen;
	private static long clientReadyAtMs = -1L;

	private static JoinPhase phase = JoinPhase.NONE;
	private static long phaseStartMs = -1L;
	private static long joinStartMs = -1L;
	private static final Map<JoinPhase, Long> phaseTimes = new EnumMap<JoinPhase, Long>(JoinPhase.class);

	private static @Nullable ConnectScreen suppressedConnectScreen;
	private static @Nullable Connection mirroredLoginConnection;
	private static @Nullable Screen resourceScreen;
	private static boolean resourcePlaceholderAttempted;
	private static boolean resourcePreparation;
	private static boolean preparationCancelled;
	private static Screen connectionScreen;
	private static boolean connectPlaceholderAttempted;
	private static @Nullable OutgoingWorld outgoing;

	private NoLoadingScreen() {}

	public static void initialize() {
		NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
		LOGGER.info("NoLoadingScreen ready (enabled={})", Boolean.valueOf(config.enabled));
	}

	public static LoadingScenario scenario() {
		return activeScenario;
	}

	public static JoinPhase phase() {
		return phase;
	}

	private static void enterPhase(final JoinPhase next) {
		if (phase == next || !NoLoadingScreenConfig.effective().enabled) return;

		long now = ClientRuntime.millis();
		if (phase != JoinPhase.NONE && phaseStartMs >= 0L) {
			Long existing = phaseTimes.get(phase);
			phaseTimes.put(phase, Long.valueOf((existing != null ? existing.longValue() : 0L) + (now - phaseStartMs)));
		}
		if (joinStartMs < 0L) {
			joinStartMs = now;
			phaseTimes.clear();
		}

		phase = next;
		phaseStartMs = now;
		markTimeline("Loading phase: " + next.name().toLowerCase(Locale.ROOT).replace('_', ' '));
	}

	private static void finishPhases() {
		if (joinStartMs < 0L) {
			clearPhases();
			return;
		}

		long now = ClientRuntime.millis();
		if (phase != JoinPhase.NONE && phaseStartMs >= 0L) {
			Long existing = phaseTimes.get(phase);
			phaseTimes.put(phase, Long.valueOf((existing != null ? existing.longValue() : 0L) + (now - phaseStartMs)));
		}
		long total = now - joinStartMs;
		for (Map.Entry<JoinPhase, Long> entry : phaseTimes.entrySet()) {
			LOGGER.info(
				"{} took {}ms.",
				entry.getKey().name().toLowerCase(Locale.ROOT).replace('_', ' '),
				entry.getValue()
			);
		}
		LOGGER.info("Total loading time: {}ms.", Long.valueOf(total));
		clearPhases();
	}

	private static void clearPhases() {
		phase = JoinPhase.NONE;
		phaseStartMs = -1L;
		joinStartMs = -1L;
		phaseTimes.clear();
	}

	// --- Singleplayer resource preparation & integrated server boot ---

	public static void onPreparingResources() {
		onPreparingResources(null, null);
	}

	public static void onPreparingResources(
		final LevelStorageSource.@Nullable LevelStorageAccess access,
		final @Nullable Dynamic<?> levelDataTag
	) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		onPreparingResources(access, levelDataTag, false);
	}

	public static void onPreparingResources(
		final LevelStorageSource.@Nullable LevelStorageAccess access,
		final @Nullable Dynamic<?> levelDataTag, final boolean newWorld
	) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null) return;
		NoLoadingScreenConfig.beginTransition();
		selectSingleplayerWorld(newWorld);
		resourcePreparation = true;
		preparationCancelled = false;
		resourceScreen = ClientUi.screen(minecraft);
		resourcePlaceholderAttempted = false;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		WorldPreload.reset();
		if (!config.accelerates(activeScenario)) return;
		if (activeScenario == LoadingScenario.SINGLEPLAYER_LOAD_WORLD && singleplayerPreload(config) && access != null) {
			WorldPreload.begin(access, levelDataTag);
		}
		enterPhase(JoinPhase.PREPARING_RESOURCES);
		tryResourcePlaceholder();
	}

	public static void beginSingleplayerPreload(
		final LevelStorageSource.@Nullable LevelStorageAccess access,
		final @Nullable Dynamic<?> levelDataTag
	) {
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (activeScenario == LoadingScenario.SINGLEPLAYER_LOAD_WORLD && access != null
			&& config.accelerates(activeScenario) && singleplayerPreload(config) && !WorldPreload.hasTarget()) {
			WorldPreload.begin(access, levelDataTag);
		}
	}

	/** Includes vanilla preparation, whose policy must survive the empty-session boot handoff. */
	public static boolean preparingWorld() {
		return resourcePreparation;
	}

	public static void selectSingleplayerWorld(final boolean newWorld) {
		activeScenario = newWorld ? LoadingScenario.SINGLEPLAYER_CREATE_WORLD : LoadingScenario.SINGLEPLAYER_LOAD_WORLD;
	}

	public static boolean acceleratesSingleplayerWorld() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		return activeScenario.isSingleplayerWorldLoad() ? config.accelerates(activeScenario) : config.singleplayerLoadWorld();
	}

	private static boolean singleplayerPreload(final NoLoadingScreenConfig config) {
		return activeScenario == LoadingScenario.SINGLEPLAYER_CREATE_WORLD
			? config.singleplayerCreatePreload() : config.singleplayerPreload();
	}

	public static boolean preparingResources() {
		return preparingWorld() && NoLoadingScreenConfig.effective().accelerates(activeScenario);
	}

	public static boolean preparationCancelled() {
		return preparationCancelled;
	}

	public static boolean consumeCancelledPreparation() {
		if (!preparationCancelled) return false;
		preparationCancelled = false;
		return true;
	}

	public static void tryResourcePlaceholder() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (WorldPreload.hasTarget()) return;
		if (preparingResources() && !resourcePlaceholderAttempted && PlaceholderRegistries.ready() != null) {
			resourcePlaceholderAttempted = true;
			RegistryAccess.Frozen registries = PlaceholderRegistries.ready();
			if (registries != null) {
				PlaceholderWorld.synthesise(registries, null, null, new Vec3(0.5, 80.0, 0.5), 0.0F, 0.0F, true);
			}
		}
	}

	public static void beginNewWorldPreview(final @Nullable WorldStem stem) {
		if (activeScenario == LoadingScenario.SINGLEPLAYER_CREATE_WORLD
			&& NoLoadingScreenConfig.effective().singleplayerCreatePreload()) {
			WorldPreload.beginNewWorld(stem);
		}
	}

	public static void onSingleplayerLoadStart(final RegistryAccess.@Nullable Frozen registries, final LevelLoadingScreen screen) {
		onSingleplayerLoadStart(registries, null, screen);
	}

	public static void onSingleplayerLoadStartWithStem(final @Nullable WorldStem stem, final LevelLoadingScreen screen) {
		RegistryAccess.Frozen registries = stem != null ? WorldPreloadPlatform.registriesOf(stem) : PlaceholderRegistries.ready();
		onSingleplayerLoadStart(registries, stem, screen);
	}

	private static void onSingleplayerLoadStart(
		final RegistryAccess.@Nullable Frozen registries,
		final @Nullable WorldStem stem,
		final LevelLoadingScreen screen
	) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (!activeScenario.isSingleplayerWorldLoad()) selectSingleplayerWorld(false);
		NoLoadingScreenConfig.continueTransition();
		resourcePreparation = false;
		preparationCancelled = false;
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (!config.accelerates(activeScenario)) {
			WorldPreload.reset();
			return;
		}
		if (!singleplayerPreload(config)) {
			WorldPreload.reset();
		}
		enterPhase(JoinPhase.SERVER_BOOT);
		overlayListener = LoadingHud.listenerOf(screen);
		levelReadySeen = false;
		LoadingHud.resetSmoothing();
		if (activeScenario == LoadingScenario.SINGLEPLAYER_LOAD_WORLD && singleplayerPreload(config) && stem != null && WorldPreload.hasTarget()) {
			PlaceholderWorld.uninstall();
			if (WorldPreload.tryInstallFromWorldStem(stem)) {
				markTimeline("Preload placeholder installed");
				return;
			}
		}
		if (PlaceholderWorld.active()) {
			markTimeline("Early placeholder retained");
			return;
		}
		RegistryAccess.Frozen targetRegistries = registries != null ? registries : PlaceholderRegistries.ready();
		installSingleplayerPlaceholder(targetRegistries);
	}

	static void installSingleplayerPlaceholder(final RegistryAccess.Frozen targetRegistries) {
		if (targetRegistries != null
			&& PlaceholderWorld.synthesise(targetRegistries, null, null, new Vec3(0.5, 80.0, 0.5), 0.0F, 0.0F, true)) {
			markTimeline("Placeholder installed");
		}
	}

	// --- Initial multiplayer join & backend server / dimension switches ---

	private static void tryConnectPlaceholder() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (suppressedConnectScreen == null || connectPlaceholderAttempted || !NoLoadingScreenConfig.effective().multiplayerJoin()) {
			return;
		}
		if (hasActiveConfigOrPlayProtocol(Minecraft.getInstance())) {
			connectPlaceholderAttempted = true;
			return;
		}
		RegistryAccess.Frozen registries = PlaceholderRegistries.ready();
		if (registries == null) return;
		connectPlaceholderAttempted = true;
		boolean dismissCurrent = ClientUi.screen(Minecraft.getInstance()) == suppressedConnectScreen;
		if (PlaceholderWorld.synthesise(registries, null, null, new Vec3(0.5, 80.0, 0.5), 0.0F, 0.0F, dismissCurrent)) {
			markTimeline("Initial server join placeholder installed");
		}
	}

	public static boolean hidesConnectScreen(final @Nullable Screen screen) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		return screen != null
			&& screen == suppressedConnectScreen
			&& NoLoadingScreenConfig.effective().multiplayerJoin();
	}

	public static boolean hasActivePlayProtocol(final Minecraft minecraft) {
		return hasActiveConfigOrPlayProtocol(minecraft);
	}

	public static boolean hasActiveConfigOrPlayProtocol(final Minecraft minecraft) {
		if (minecraft.getConnection() != null) return true;
		ConnectScreen connect = suppressedConnectScreen;
		if (connect != null) {
			Connection conn = ((ConnectScreenAccessor) connect).nls$connection();
			if (conn != null) {
				PacketListener listener = conn.getPacketListener();
				if (listener instanceof ClientGamePacketListener) {
					return true;
				}
			}
		}
		Connection pending = ((PendingConnectionAccessor) minecraft).nls$pendingConnection();
		if (pending != null) {
			PacketListener listener = pending.getPacketListener();
			return listener instanceof ClientGamePacketListener;
		}
		return false;
	}

	public static boolean shouldKeepEnginesForAdoption() {
		return outgoing != null || SavingWorldView.pending() || SavingWorldView.retainingScene();
	}

	public static void retireOutgoingLightQueue(final @Nullable ClientLevel level) {
		if (level != null && (outgoing != null && outgoing.level() == level || SavingWorldView.retains(level))) {
			((RetainedLightQueue) level).nls$retireLightQueue();
		}
	}

	public static void onLoginStart() {
		onLoginStart(null);
	}

	public static void onLoginStart(final @Nullable Object loginPacket) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		NoLoadingScreenConfig.continueTransition();
		resourcePreparation = false;
		preparationCancelled = false;
		Minecraft minecraft = Minecraft.getInstance();
		boolean local = isLocalGame(minecraft);
		boolean proxyTransfer = !local && (remoteWorldJoined || minecraft.level != null);
		initialRemoteJoin = !local && !proxyTransfer;
		boolean promoted = false;
		if (local) {
			if (!activeScenario.isSingleplayerWorldLoad()) selectSingleplayerWorld(false);
			if (!singleplayerPreload(NoLoadingScreenConfig.effective())) {
				WorldPreload.reset();
			} else {
				WorldPreload.pump(minecraft);
				if (loginPacket != null && WorldPreload.tryBeginPromotion(loginPacket)) {
					promoted = true;
				} else {
					WorldPreload.prepareHandoff();
				}
			}
		} else if (initialRemoteJoin) {
			activeScenario = LoadingScenario.MULTIPLAYER_JOIN_SERVER;
			WorldPreload.reset();
		} else {
			activeScenario = LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD;
			WorldPreload.reset();
			if (acceleratesLoading()) {
				beginTimeline("Multiplayer server transfer login started");
				if (minecraft.level != null) {
					((RetainedLightQueue) minecraft.level).nls$retireLightQueue();
				}
				if (minecraft.player != null) {
					CapeContinuity.capture(minecraft.player);
				}
				TransferHud.retain();
			}
		}
		if ((local || initialRemoteJoin) && minecraft.getMusicManager() != null) {
			minecraft.getMusicManager().stopPlaying();
		}
		TransferHud.worldArriving(minecraft);
		clearMirroredLoginConnection(minecraft);
		suppressedConnectScreen = null;
		connectPlaceholderAttempted = false;
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		outgoing = null;
		if (!promoted) {
			if (local) {
				WorldPreload.captureLookBeforeUninstall(PlaceholderWorld.currentLook());
			}
			PlaceholderWorld.captureCape();
			PlaceholderWorld.uninstall();
		}
		beginWorldLoad(local ? minecraft.getProgressListener() : null);
	}

	public static void onRespawnStarting(final boolean dimensionChanged) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		NoLoadingScreenConfig.beginTransition();
		Minecraft minecraft = Minecraft.getInstance();
		WorldPreload.reset();
		boolean local = isLocalGame(minecraft);
		if (local) {
			activeScenario = dimensionChanged
				? LoadingScenario.SINGLEPLAYER_NEW_DIMENSION
				: activeScenario.isSingleplayerWorldLoad() ? activeScenario : LoadingScenario.SINGLEPLAYER_LOAD_WORLD;
		} else {
			activeScenario = LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD;
		}
		if (dimensionChanged && acceleratesLoading()) {
			if (minecraft.level != null) {
				((RetainedLightQueue) minecraft.level).nls$retireLightQueue();
			}
			if (minecraft.player != null) {
				CapeContinuity.capture(minecraft.player);
			}
			if (!local) {
				TransferHud.retain();
				TransferHud.worldArriving(minecraft);
			}
		}
		if (dimensionChanged || !local) beginWorldLoad(null);
	}

	private static void beginWorldLoad(final @Nullable StoringChunkProgressListener progress) {
		resetLevelReadiness();
		if (!acceleratesLoading()) return;
		waitingForTerrain = true;
		LoadingWork.worldArriving();
		loadStartMs = ClientRuntime.millis();
		if (progress != null) overlayListener = progress;
		LoadingHud.resetSmoothing();
		enterPhase(JoinPhase.RECEIVING_CHUNKS);
		markTimeline("Waiting for world data");
	}

	public static void onWaitingForNewLevel() {
		Minecraft client = Minecraft.getInstance();
		onWaitingForNewLevel(client.player, client.level);
	}

	public static void onWaitingForNewLevel(final @Nullable LocalPlayer player, final @Nullable ClientLevel level) {
		if (!waitingForTerrain || !acceleratesLoading()) return;
		Minecraft client = Minecraft.getInstance();
		if (player == null || level == null || player != client.player || level != client.level || LevelAccess.entityLevel(player) != level) return;
		incomingPlayer = player;
		incomingLevel = level;
		if (!WorldPreload.isPromotedSession()) PlaceholderVisuals.resetView(player);
		CapeContinuity.restore(player, false);
		Screen current = ClientUi.screen(client);
		if (current instanceof ReceivingLevelScreen receiving) {
			receivingScreen = receiving;
		} else if (current instanceof LevelLoadingScreen) {
			ClientUi.setScreen(client, null);
		}
		reconcileReadiness(client);
	}

	public static void onReceivingScreenMounted(final ReceivingLevelScreen screen) {
		Minecraft client = Minecraft.getInstance();
		if (!matchesIncomingWorld(client) || !(waitingForTerrain || gateReleased) || ClientUi.screen(client) != screen) return;
		receivingScreen = screen;
		reconcileReadiness(client);
	}

	public static void onLevelTornDown() {
		if (!waitingForTerrain) {
			resetLevelReadiness();
		}
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		PlaceholderWorld.uninstall();
	}

	private static void resetLevelReadiness() {
		incomingPlayer = null;
		incomingLevel = null;
		positionAccepted = false;
		receivingScreen = null;
		loadStartMs = -1L;
		gateReleased = false;
		waitingForTerrain = false;
		clearHold();
		levelReadySeen = false;
		clientReadyAtMs = -1L;
		clearOverlay();
	}

	public static void onDisconnected() {
		onDisconnected(true);
	}

	private static void onDisconnected(final boolean cancelPreparation) {
		NoLoadingScreenConfig.endTransition();
		connectionScreen = null;
		if (cancelPreparation && resourcePreparation) {
			preparationCancelled = true;
		}
		resourcePreparation = false;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft != null) clearMirroredLoginConnection(minecraft);
		WorldPreload.reset();
		TransferHud.disconnect();
		CapeContinuity.clear();
		LocalSkinContinuity.clear();
		activeScenario = LoadingScenario.NONE;
		initialRemoteJoin = false;
		remoteWorldJoined = false;
		suppressedConnectScreen = null;
		connectPlaceholderAttempted = false;
		waitingForTerrain = false;
		onLevelTornDown();
		outgoing = null;
		clearPhases();
		timelineStart = -1L;
		timelineLast = -1L;
		LoadingWork.reset();
	}

	private static void clearMirroredLoginConnection(final Minecraft minecraft) {
		Connection mirrored = mirroredLoginConnection;
		mirroredLoginConnection = null;
		if (mirrored != null) {
			PendingConnectionAccessor accessor = (PendingConnectionAccessor) minecraft;
			if (accessor.nls$pendingConnection() == mirrored) {
				accessor.nls$setPendingConnection(null);
			}
		}
	}

	private static void cancelSuppressedConnect() {
		Minecraft minecraft = Minecraft.getInstance();
		ConnectScreen connect = suppressedConnectScreen;
		suppressedConnectScreen = null;
		connectPlaceholderAttempted = false;
		clearMirroredLoginConnection(minecraft);
		Screen parent = null;
		if (connect != null) {
			ConnectScreenAccessor accessor = (ConnectScreenAccessor) connect;
			parent = accessor.nls$parent();
			synchronized (connect) {
				accessor.nls$setAborted(true);
				ClientRuntime.cancelConnectChannel(connect);
				Connection connection = accessor.nls$connection();
				if (connection != null) {
					connection.disconnect(ClientUi.abortConnection());
				}
			}
		}
		onDisconnected();
		ClientUi.setScreen(minecraft, parent != null ? parent : new TitleScreen());
	}

	public static void onPlaceholderFailed() {
		WorldPreload.reset();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null
			|| (ClientUi.screen(minecraft) != null && !(ClientUi.screen(minecraft) instanceof LoadingPauseScreen))) {
			return;
		}
		if (suppressedConnectScreen != null) {
			ConnectScreen fallbackConnect = suppressedConnectScreen;
			suppressedConnectScreen = null;
			clearMirroredLoginConnection(minecraft);
			ClientUi.setScreen(minecraft, fallbackConnect);
			return;
		}
		Screen fallback = waitingScreen();
		if (fallback != null) ClientUi.setScreen(minecraft, fallback);
	}

	public static boolean hasCreationFallback() {
		return activeScenario == LoadingScenario.SINGLEPLAYER_CREATE_WORLD && overlayListener != null;
	}

	public static void restoreCreationFallback() {
		Minecraft client = Minecraft.getInstance();
		if (hasCreationFallback() && !PlaceholderWorld.active() && client.level == null && ClientUi.screen(client) == null) {
			ClientUi.setScreen(client, waitingScreen());
		}
	}

	public static @Nullable Screen waitingScreen() {
		if (SavingWorldView.saving()) return new GenericDirtMessageScreen(ClientUi.savingLevel());
		if (suppressedConnectScreen != null) return suppressedConnectScreen;
		if (resourceScreen != null) return resourceScreen;
		return overlayListener == null ? null : new LevelLoadingScreen(overlayListener);
	}

	public static void tickPlaceholder() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		Minecraft minecraft = Minecraft.getInstance();
		tryResourcePlaceholder();
		tryConnectPlaceholder();
		tickSuppressedConnect(minecraft);
		WorldPreload.pump(minecraft);
		WorldPreload.tickPostPromotion();
		reconcileReadiness(minecraft);

		try {
			PlaceholderWorld.tick();
		} catch (Throwable failure) {
			PlaceholderWorld.onRenderFailed(failure);
		}
	}

	public static void onChunkReceived(final @Nullable ClientLevel level) {
		if (waitingForTerrain && level != null && incomingLevel == level) {
			reconcileReadiness(Minecraft.getInstance());
		}
	}

	private static void reconcileReadiness(final Minecraft client) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (waitingForTerrain && canReleaseTerrain()) {
			onGateReleased();
			onLevelReady();
		}
		if (gateReleased && matchesIncomingWorld(client) && receivingScreen != null) {
			ReceivingLevelScreen screen = receivingScreen;
			receivingScreen = null;
			if (ClientUi.screen(client) == screen) {
				if (timelineActive()) markTimeline("Terrain screen dismissed");
				screen.onClose();
			}
		}
		completeJoinWhenReady();
	}

	private static void tickSuppressedConnect(final Minecraft minecraft) {
		ConnectScreen connect = suppressedConnectScreen;
		if (connect == null) {
			clearMirroredLoginConnection(minecraft);
			return;
		}
		if (minecraft.level != null) {
			suppressedConnectScreen = null;
			connectPlaceholderAttempted = false;
			clearMirroredLoginConnection(minecraft);
			return;
		}
		ConnectScreenAccessor accessor = (ConnectScreenAccessor) connect;
		Connection connection = accessor.nls$connection();
		PendingConnectionAccessor pendingAccessor = (PendingConnectionAccessor) minecraft;
		boolean inLoginPhase = connection != null
			&& connection.isConnected()
			&& connection.getPacketListener() instanceof ClientLoginPacketListener;
		if (inLoginPhase) {
			if (pendingAccessor.nls$pendingConnection() == null) {
				pendingAccessor.nls$setPendingConnection(connection);
				mirroredLoginConnection = connection;
			}
		} else {
			clearMirroredLoginConnection(minecraft);
		}
		if (ClientUi.screen(minecraft) != connect) {
			if (pendingAccessor.nls$pendingConnection() == connection && connection != null) {
				if (!connection.isConnected()) {
					clearMirroredLoginConnection(minecraft);
					connection.handleDisconnection();
				}
			} else {
				connect.tick();
			}
		}
	}

	public static boolean openLoadingPauseScreen() {
		Minecraft minecraft = Minecraft.getInstance();
		if (!isLoading()) return false;
		if (ClientUi.screen(minecraft) != null) return true;
		if (suppressedConnectScreen != null) {
			ClientUi.setScreen(
				minecraft,
				new LoadingPauseScreen(
					suppressedConnectScreen.getTitle(),
					NoLoadingScreen::cancelSuppressedConnect
				)
			);
		} else {
			ClientUi.setScreen(
				minecraft,
				new LoadingPauseScreen(
					SavingWorldView.retainingScene() ? ClientUi.savingLevel() : ClientUi.translatable(phase.translationKey()),
					(Runnable) null
				)
			);
		}
		return true;
	}

	public static void onScreenChanging(final @Nullable Screen screen) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (screen instanceof ConnectScreen) {
			if (screen == connectionScreen) return;
			onDisconnected();
			connectionScreen = screen;
			NoLoadingScreenConfig.beginTransition();
			initialRemoteJoin = true;
			activeScenario = LoadingScenario.MULTIPLAYER_JOIN_SERVER;
			if (NoLoadingScreenConfig.effective().multiplayerJoin()) {
				suppressedConnectScreen = (ConnectScreen) screen;
				connectPlaceholderAttempted = false;
				beginTimeline("Remote server connection started");
				enterPhase(JoinPhase.CONFIGURING);
				tryConnectPlaceholder();
			}
			return;
		}
		if (resourcePreparation && screen != null && screen != resourceScreen
			&& !(screen instanceof LevelLoadingScreen
				|| screen instanceof ReceivingLevelScreen
				|| screen instanceof GenericDirtMessageScreen
				|| ScreenTransitions.isLocalScreen(screen))) {
			onDisconnected(screen instanceof DisconnectedScreen
				|| screen instanceof AlertScreen
				|| screen instanceof TitleScreen
				|| screen instanceof JoinMultiplayerScreen);
			return;
		}
		if (screen instanceof DisconnectedScreen
			|| screen instanceof AlertScreen
			|| screen instanceof TitleScreen
			|| screen instanceof JoinMultiplayerScreen) {
			onDisconnected();
		}
	}

	public static boolean placeholderActive() {
		return PlaceholderWorld.active();
	}

	public static boolean isLoading() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		return PlaceholderWorld.active()
			|| acceleratesLoading() && (phase != JoinPhase.NONE || holdActive || waitingForTerrain);
	}

	/** Evaluates the scenario captured at entry, including entries using vanilla loading. */
	public static boolean acceleratesLoading() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (activeScenario != LoadingScenario.NONE) return config.accelerates(activeScenario);
		Minecraft minecraft = Minecraft.getInstance();
		return isLocalGame(minecraft) ? config.singleplayerLoadWorld()
			: initialRemoteJoin ? config.multiplayerJoin() : config.multiplayerTransfer();
	}

	public static boolean canReleaseTerrain() {
		Minecraft client = Minecraft.getInstance();
		if (!acceleratesLoading() || !matchesIncomingWorld(client)) return false;
		return isLocalGame(client) || positionAccepted && hasPlayerChunk(client.level, client.player);
	}

	private static boolean matchesIncomingWorld(final Minecraft client) {
		return incomingPlayer != null && incomingPlayer == client.player
			&& incomingLevel != null && incomingLevel == client.level
			&& LevelAccess.entityLevel(incomingPlayer) == incomingLevel;
	}

	public static boolean isPlayerReady(final LocalPlayer player) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null || player == null || LevelAccess.entityLevel(player) != client.level) return false;
		if (acceleratesLoading()) {
			return hasPlayerChunk(client.level, player)
				&& (isLocalGame(client) || !waitingForTerrain || player == client.player && canReleaseTerrain());
		}
		Screen current = ClientUi.screen(client);
		return !(current instanceof ReceivingLevelScreen)
			&& !(current instanceof LevelLoadingScreen)
			&& hasPlayerChunk(client.level, player);
	}

	public static boolean canRevealConfigScreen() {
		return false;
	}

	public static Component blockedMessage(final boolean command) {
		return ClientUi.translatable(
			command ? "noloadingscreen.message.commandBlocked" : "noloadingscreen.message.chatBlocked"
		).withStyle(ChatFormatting.RED);
	}

	public static boolean blockOutgoingMessage(final boolean command) {
		if (!isLoading()) return false;
		ClientUi.systemMessage(Minecraft.getInstance(), blockedMessage(command));
		return true;
	}

	public static void onGateReleased() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;
		boolean chunkPresent = player != null
			&& level != null
			&& LevelAccess.hasChunk(level, Mth.floor(player.getX()) >> 4, Mth.floor(player.getZ()) >> 4);
		if (!gateReleased) {
			gateReleased = true;
			markTimeline("Loading gate released");
			if (!chunkPresent && player != null && isLocalGame(minecraft)) {
				holdActive = true;
				heldPlayer = player;
				holdPos = player.position();
				player.setOnGround(false);
			}
		}
	}

	private static void onLevelReady() {
		levelReadySeen = true;
		waitingForTerrain = false;
		if (loadStartMs < 0L) return;

		clientReadyAtMs = ClientRuntime.millis();
		loadStartMs = -1L;
		LoadingWork.worldArriving();
		markTimeline("Player entered the world");
	}

	public static void onVanillaReceivingScreenClosed() {
		if (!ReplayCompatibility.isReplayPlaybackActive() && !acceleratesLoading() && !gateReleased) {
			onLevelReady();
			reconcileReadiness(Minecraft.getInstance());
		}
	}

	private static void completeJoinWhenReady() {
		if (!NoLoadingScreenConfig.transitionActive()) return;
		if (PlaceholderWorld.active()) return;
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || LevelAccess.entityLevel(client.player) != client.level) return;

		boolean accelerated = acceleratesLoading();
		if (!accelerated && !levelReadySeen && isPlayerReady(client.player)) levelReadySeen = true;
		if (initialRemoteJoin) {
			if (acceleratesLoading()) {
				if (!canReleaseTerrain() || !levelReadySeen) return;
			} else {
				if (!isPlayerReady(client.player)) return;
			}
			initialRemoteJoin = false;
			remoteWorldJoined = true;
		} else {
			if (!levelReadySeen) return;
			if (!hasPlayerChunk(client.level, client.player)) return;
		}

		clearOverlay();
		loadStartMs = -1L;
		waitingForTerrain = false;
		activeScenario = LoadingScenario.NONE;
		if (accelerated) {
			if (clientReadyAtMs >= 0L) {
				LOGGER.info(
					"World data became available {}ms after player entry.",
					Long.valueOf(ClientRuntime.millis() - clientReadyAtMs)
				);
			}
			if (timelineActive()) endTimeline("World ready");
			finishPhases();
		} else {
			clearPhases();
			timelineStart = -1L;
			timelineLast = -1L;
		}
		clientReadyAtMs = -1L;
		clearHold();
		WorldPreload.endPromotedSession();
		connectionScreen = null;
		NoLoadingScreenConfig.endTransition();
	}

	public static Component vanillaLoadingMessage() {
		if (suppressedConnectScreen != null) return suppressedConnectScreen.getTitle();
		if (resourceScreen != null) return resourceScreen.getTitle();
		return ClientUi.translatable("multiplayer.downloadingTerrain");
	}

	public static @Nullable StoringChunkProgressListener overlayListener() {
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (!config.showsOverlay(activeScenario)) return null;
		StoringChunkProgressListener listener = overlayListener;
		Minecraft minecraft = Minecraft.getInstance();
		if (listener == null && isLocalGame(minecraft)) {
			listener = minecraft.getProgressListener();
		}
		if (listener == null) return null;
		if (minecraft.player == null || minecraft.level == null) {
			return PlaceholderWorld.active() ? listener : null;
		}
		if (!PlaceholderWorld.active()
			&& levelReadySeen
			&& hasPlayerChunk(minecraft.level, minecraft.player)) {
			clearOverlay();
			return null;
		}
		return listener;
	}

	public static boolean shouldDrawOverlay() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		if (SavingWorldView.retainingScene()) return SavingWorldView.visible();
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (!config.showsOverlay(activeScenario)) return false;
		return PlaceholderWorld.active()
			|| waitingForTerrain
			|| overlayListener() != null;
	}

	private static void clearOverlay() {
		overlayListener = null;
	}

	private static void clearHold() {
		holdActive = false;
		heldPlayer = null;
		holdPos = Vec3.ZERO;
	}

	public static void onPlayerPositionReceived() {
		Minecraft client = Minecraft.getInstance();
		onPlayerPositionReceived(client.player, client.level);
	}

	public static void onPlayerPositionReceived(final @Nullable LocalPlayer player, final @Nullable ClientLevel level) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		Minecraft client = Minecraft.getInstance();
		if (player == null || player != client.player || level != client.level || LevelAccess.entityLevel(player) != level) return;
		if (matchesIncomingWorld(client) && !positionAccepted) {
			positionAccepted = true;
			if (!WorldPreload.isPromotedSession()) PlaceholderVisuals.resetView(player);
		}
		CapeContinuity.restore(player, true);
		if (holdActive && player == heldPlayer) holdPos = player.position();
		reconcileReadiness(client);
	}

	private static boolean shouldHold(final LocalPlayer player) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		if (!holdActive) return false;
		ClientLevel level = Minecraft.getInstance().level;
		if (!NoLoadingScreenConfig.effective().enabled || player != heldPlayer || level == null
			|| LevelAccess.entityLevel(player) != level || player.isPassenger()) {
			clearHold();
			return false;
		}
		if (LevelAccess.hasChunk(level, holdPos)) {
			clearHold();
			markTimeline("Player chunk received; normal physics resumed");
			return false;
		}
		return true;
	}

	public static void beforePlayerRender() {
		if (!acceleratesLoading() || PlaceholderWorld.active() || WorldPreload.isPromotedSession()) return;
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null || client.level == null || LevelAccess.entityLevel(player) != client.level) return;
		if (!isPlayerReady(player) || player.tickCount == 0) {
			PlaceholderVisuals.resetView(player);
		}
	}

	public static boolean beforePlayerTick(final LocalPlayer player) {
		if (!acceleratesLoading() || PlaceholderWorld.owns(player)) return false;
		Minecraft client = Minecraft.getInstance();
		if (waitingForTerrain && !isLocalGame(client) && player == incomingPlayer
			&& matchesIncomingWorld(client) && !canReleaseTerrain()) {
			PlaceholderVisuals.tickIdle(player);
			return true;
		}
		if (!WorldPreload.isPromotedSession() && !isPlayerReady(player)) {
			PlaceholderVisuals.tickIdle(player);
		}
		return false;
	}

	public static void beforePlayerAiStep(final LocalPlayer player) {
		if (shouldHold(player)) player.setOnGround(false);
	}

	public static void onPlayerAiStep(final LocalPlayer player) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (!shouldHold(player)) return;
		player.setDeltaMovement(Vec3.ZERO);
		player.setPos(holdPos.x, holdPos.y, holdPos.z);
		player.setOnGround(false);
		player.resetFallDistance();
	}

	public static boolean blocksPrematureMovementPacket(final net.minecraft.network.protocol.Packet<?> packet) {
		if (!(packet instanceof net.minecraft.network.protocol.game.ServerboundMovePlayerPacket)) return false;
		Minecraft client = Minecraft.getInstance();
		return acceleratesLoading() && !isLocalGame(client) && waitingForTerrain && !positionAccepted;
	}

	// --- Diagnostics ---

	public static boolean timelineActive() {
		return timelineStart >= 0L;
	}

	public static void beginTimeline(final String label) {
		if (!NoLoadingScreenConfig.effective().enabled) return;
		long now = ClientRuntime.millis();
		timelineStart = now;
		timelineLast = now;
		LOGGER.info("{}.", label);
	}

	public static void markTimeline(final String label) {
		if (!NoLoadingScreenConfig.effective().enabled) return;
		if (timelineStart < 0L) {
			beginTimeline(label);
			return;
		}
		long now = ClientRuntime.millis();
		LOGGER.info("{} after {}ms.", label, Long.valueOf(now - timelineLast));
		timelineLast = now;
	}

	public static void endTimeline(final String label) {
		markTimeline(label);
		timelineStart = -1L;
		timelineLast = -1L;
	}

	private static boolean isLocalGame(final Minecraft minecraft) {
		return minecraft.isLocalServer() || minecraft.getSingleplayerServer() != null;
	}

	private static boolean hasPlayerChunk(final ClientLevel level, final LocalPlayer player) {
		ChunkPos chunkPos = player.chunkPosition();
		return LevelAccess.hasChunk(level, chunkPos) && !WorldPreload.isUnverifiedSeed(chunkPos);
	}
}
