package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.mixin.ConnectingScreenAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PendingConnectionAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.gui.screen.AlertScreen;
import net.minecraft.client.gui.screen.ConnectingScreen;
import net.minecraft.client.gui.screen.DirtMessageScreen;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.DownloadTerrainScreen;
import net.minecraft.client.gui.screen.MainMenuScreen;
import net.minecraft.client.gui.screen.MultiplayerScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.WorkingScreen;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.INetHandler;
import net.minecraft.network.NetworkManager;
import net.minecraft.client.network.login.IClientLoginNetHandler;
import net.minecraft.client.network.play.IClientPlayNetHandler;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraft.world.chunk.listener.TrackingChunkStatusListener;
import net.minecraft.world.storage.IServerConfiguration;
import net.minecraft.world.storage.SaveFormat;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Coordinates singleplayer loading scenes, world preloading, and multiplayer continuity (1.16.5). */
public final class NoLoadingScreen {
	public static final String MOD_ID = "noloadingscreen";
	public static final Logger LOGGER = LogManager.getLogger("NoLoadingScreen");

	private static LoadingScenario activeScenario = LoadingScenario.NONE;

	private static long loadStartMs = -1L;
	private static boolean holdActive;
	@Nullable private static ClientPlayerEntity heldPlayer;
	private static Vector3d holdPos = Vector3d.ZERO;

	private static boolean initialRemoteJoin;
	private static boolean remoteWorldJoined;
	@Nullable private static ClientPlayerEntity positionedPlayer;

	private static long timelineStart = -1L;
	private static long timelineLast = -1L;

	@Nullable private static TrackingChunkStatusListener overlayTracker;
	private static boolean levelReadySeen;
	private static long clientReadyAtMs = -1L;

	private static JoinPhase phase = JoinPhase.NONE;
	private static long phaseStartMs = -1L;
	private static long joinStartMs = -1L;
	private static final Map<JoinPhase, Long> phaseTimes = new EnumMap<JoinPhase, Long>(JoinPhase.class);

	@Nullable private static ConnectingScreen suppressedConnectScreen;
	@Nullable private static NetworkManager mirroredLoginConnection;
	@Nullable private static Screen resourceScreen;
	private static boolean resourcePlaceholderAttempted;
	private static boolean resourcePreparation;
	private static boolean preparationCancelled;
	private static Screen connectionScreen;
	private static boolean connectPlaceholderAttempted;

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
		onPreparingResources(false);
	}

	public static void onPreparingResources(final boolean newWorld) {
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
		enterPhase(JoinPhase.PREPARING_RESOURCES);
		tryResourcePlaceholder();
	}

	public static void beginSingleplayerPreload(@Nullable final SaveFormat.LevelSave access) {
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (activeScenario == LoadingScenario.SINGLEPLAYER_LOAD_WORLD && access != null
			&& config.accelerates(activeScenario) && singleplayerPreload(config) && !WorldPreload.hasTarget()) {
			WorldPreload.begin(access);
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
			DynamicRegistries.Impl registries = PlaceholderRegistries.ready();
			if (registries != null) {
				PlaceholderWorld.synthesise(
					registries, null, null, new Vector3d(0.5, 80.0, 0.5), 0.0F, 0.0F, true
				);
			}
		}
	}

	public static void beginNewWorldPreview(@Nullable final DynamicRegistries.Impl registries, @Nullable final IServerConfiguration worldData) {
		if (activeScenario == LoadingScenario.SINGLEPLAYER_CREATE_WORLD
			&& NoLoadingScreenConfig.effective().singleplayerCreatePreload()) {
			WorldPreload.beginNewWorld(registries, worldData);
		}
	}

	public static void onSingleplayerLoadStart(
		@Nullable final DynamicRegistries.Impl registries,
		@Nullable final WorldLoadProgressScreen screen
	) {
		onSingleplayerLoadStart(registries, null, screen);
	}

	public static void onSingleplayerLoadStart(
		@Nullable final DynamicRegistries.Impl registries,
		@Nullable final IServerConfiguration worldData,
		@Nullable final WorldLoadProgressScreen screen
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
		overlayTracker = LoadingHud.trackerOf(screen);
		levelReadySeen = false;
		LoadingHud.resetSmoothing();
		DynamicRegistries.Impl resolved = registries != null ? registries : PlaceholderRegistries.ready();
		if (activeScenario == LoadingScenario.SINGLEPLAYER_LOAD_WORLD && singleplayerPreload(config) && worldData != null && resolved != null && WorldPreload.hasTarget()) {
			PlaceholderWorld.uninstall();
			if (WorldPreload.tryInstallFromWorldStem(resolved, worldData)) {
				markTimeline("Preload placeholder installed");
				return;
			}
		}
		if (PlaceholderWorld.active()) {
			markTimeline("Early placeholder retained");
			return;
		}
		installSingleplayerPlaceholder(resolved);
	}

	static void installSingleplayerPlaceholder(final DynamicRegistries.Impl resolved) {
		if (resolved != null
			&& PlaceholderWorld.synthesise(resolved, null, null, new Vector3d(0.5, 80.0, 0.5), 0.0F, 0.0F, true)) {
			markTimeline("Placeholder installed");
		}
	}

	// --- Initial multiplayer join & transfers ---

	private static void tryConnectPlaceholder() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (suppressedConnectScreen == null
			|| connectPlaceholderAttempted
			|| !NoLoadingScreenConfig.effective().multiplayerJoin()) {
			return;
		}
		if (hasActivePlayProtocol(Minecraft.getInstance())) {
			connectPlaceholderAttempted = true;
			return;
		}
		DynamicRegistries.Impl registries = PlaceholderRegistries.ready();
		if (registries == null) return;
		connectPlaceholderAttempted = true;
		boolean dismissCurrent = ClientUi.screen(Minecraft.getInstance()) == suppressedConnectScreen;
		if (PlaceholderWorld.synthesise(
			registries, null, null, new Vector3d(0.5, 80.0, 0.5), 0.0F, 0.0F, dismissCurrent
		)) {
			markTimeline("Initial server join placeholder installed");
		}
	}

	public static boolean hidesConnectScreen(@Nullable final Screen screen) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		return screen != null
			&& screen == suppressedConnectScreen
			&& NoLoadingScreenConfig.effective().multiplayerJoin();
	}

	public static boolean hasActivePlayProtocol(final Minecraft minecraft) {
		if (minecraft.getConnection() != null) return true;
		ConnectingScreen connect = suppressedConnectScreen;
		if (connect != null) {
			NetworkManager conn = ((ConnectingScreenAccessor) connect).nls$connection();
			if (conn != null) {
				INetHandler listener = conn.getPacketListener();
				if (listener instanceof IClientPlayNetHandler) return true;
			}
		}
		NetworkManager pending = ((PendingConnectionAccessor) minecraft).nls$pendingConnection();
		if (pending != null) {
			return pending.getPacketListener() instanceof IClientPlayNetHandler;
		}
		return false;
	}

	public static void retireOutgoingLightQueue(@Nullable final ClientWorld level) {
		if (level instanceof RetainedLightQueue && SavingWorldView.retains(level)) {
			((RetainedLightQueue) level).nls$retireLightQueue();
		}
	}

	public static void onLoginStart() {
		onLoginStart(null);
	}

	public static void onLoginStart(@Nullable final Object loginPacket) {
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
			if (NoLoadingScreenConfig.effective().multiplayerTransfer()) {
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
		if (!promoted) {
			if (local) {
				WorldPreload.captureLookBeforeUninstall(PlaceholderWorld.currentLook());
			}
			PlaceholderWorld.captureCape();
			PlaceholderWorld.uninstall();
		}
		beginWorldArrival();
	}

	public static void onRespawnStarting(final boolean dimensionChanged) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		NoLoadingScreenConfig.beginTransition();
		Minecraft minecraft = Minecraft.getInstance();
		WorldPreload.reset();
		if (isLocalGame(minecraft)) {
			activeScenario = dimensionChanged
				? LoadingScenario.SINGLEPLAYER_NEW_DIMENSION
				: activeScenario.isSingleplayerWorldLoad() ? activeScenario : LoadingScenario.SINGLEPLAYER_LOAD_WORLD;
		} else {
			activeScenario = LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD;
			if (NoLoadingScreenConfig.effective().multiplayerTransfer()) {
				if (minecraft.player != null) {
					CapeContinuity.capture(minecraft.player);
				}
				TransferHud.retain();
				TransferHud.worldArriving(minecraft);
			}
		}
		beginWorldArrival();
	}

	private static void beginWorldArrival() {
		resetLevelReadiness();
		if (!acceleratesLoading()) return;
		LoadingWork.worldArriving();
		loadStartMs = ClientRuntime.millis();
		LoadingHud.resetSmoothing();
		enterPhase(JoinPhase.RECEIVING_CHUNKS);
		markTimeline("Waiting for world data");
	}

	public static void onWaitingForNewLevel() {
		if (!acceleratesLoading()) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null) {
			if (!WorldPreload.isPromotedSession()) {
				PlaceholderVisuals.resetView(minecraft.player);
			}
			CapeContinuity.restore(minecraft.player, false);
			if (isLocalGame(minecraft) && !hasPhysicalPlayerChunk(minecraft.level, minecraft.player)) {
				holdActive = true;
				heldPlayer = minecraft.player;
				holdPos = minecraft.player.position();
				minecraft.player.setOnGround(false);
			}
		}
		if (minecraft.level != null && ClientUi.screen(minecraft) instanceof DownloadTerrainScreen) {
			markTimeline("Terrain screen dismissed");
			ClientUi.setScreen(minecraft, null);
		}
		levelReadySeen = true;
		if (loadStartMs < 0L) {
			clientReadyAtMs = ClientRuntime.millis();
			loadStartMs = -1L;
			markTimeline("Player entered the world");
		}
		completeJoinWhenReady();
	}

	public static void onLevelTornDown() {
		resetLevelReadiness();
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		PlaceholderWorld.uninstall();
	}

	private static void resetLevelReadiness() {
		positionedPlayer = null;
		loadStartMs = -1L;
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
		onLevelTornDown();
		clearPhases();
		timelineStart = -1L;
		timelineLast = -1L;
		LoadingWork.reset();
	}

	private static void clearMirroredLoginConnection(final Minecraft minecraft) {
		NetworkManager mirrored = mirroredLoginConnection;
		mirroredLoginConnection = null;
		if (mirrored != null) {
			PendingConnectionAccessor accessor = (PendingConnectionAccessor) minecraft;
			if (accessor.nls$pendingConnection() == mirrored) {
				accessor.nls$setPendingConnection(null);
			}
		}
	}

	public static void cancelSuppressedConnect() {
		Minecraft minecraft = Minecraft.getInstance();
		ConnectingScreen connect = suppressedConnectScreen;
		suppressedConnectScreen = null;
		connectPlaceholderAttempted = false;
		clearMirroredLoginConnection(minecraft);
		Screen parent = null;
		if (connect != null) {
			ConnectingScreenAccessor accessor = (ConnectingScreenAccessor) connect;
			parent = accessor.nls$parent();
			accessor.nls$setAborted(true);
			NetworkManager connection = accessor.nls$connection();
			if (connection != null) {
				connection.disconnect(new TranslationTextComponent("connect.aborted"));
			}
		}
		onDisconnected();
		ClientUi.setScreen(minecraft, parent != null ? parent : new MainMenuScreen());
	}

	public static void onPlaceholderFailed() {
		WorldPreload.reset();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null
			|| (ClientUi.screen(minecraft) != null && !(ClientUi.screen(minecraft) instanceof LoadingPauseScreen))) {
			return;
		}
		if (suppressedConnectScreen != null) {
			ConnectingScreen fallbackConnect = suppressedConnectScreen;
			suppressedConnectScreen = null;
			clearMirroredLoginConnection(minecraft);
			ClientUi.setScreen(minecraft, fallbackConnect);
			return;
		}
		Screen fallback = waitingScreen();
		if (fallback != null) ClientUi.setScreen(minecraft, fallback);
	}

	@Nullable
	public static Screen waitingScreen() {
		if (SavingWorldView.saving()) return new DirtMessageScreen(ClientUi.savingLevel());
		if (suppressedConnectScreen != null) return suppressedConnectScreen;
		if (resourceScreen != null) return resourceScreen;
		return overlayTracker == null ? null : new WorldLoadProgressScreen(overlayTracker);
	}

	public static void tickPlaceholder() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		Minecraft minecraft = Minecraft.getInstance();
		tryResourcePlaceholder();
		tryConnectPlaceholder();
		tickSuppressedConnect(minecraft);
		WorldPreload.pump(minecraft);
		WorldPreload.tickPostPromotion();
		completeJoinWhenReady();

		try {
			PlaceholderWorld.tick();
		} catch (Throwable failure) {
			PlaceholderWorld.onRenderFailed(failure);
		}
	}

	private static void tickSuppressedConnect(final Minecraft minecraft) {
		ConnectingScreen connect = suppressedConnectScreen;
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
		ConnectingScreenAccessor accessor = (ConnectingScreenAccessor) connect;
		NetworkManager connection = accessor.nls$connection();
		PendingConnectionAccessor pendingAccessor = (PendingConnectionAccessor) minecraft;
		boolean inLoginPhase = connection != null
			&& connection.isConnected()
			&& connection.getPacketListener() instanceof IClientLoginNetHandler;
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
					vanillaLoadingMessage(),
					new Runnable() {
						@Override
						public void run() {
							cancelSuppressedConnect();
						}
					}
				)
			);
		} else {
			ClientUi.setScreen(
				minecraft,
				new LoadingPauseScreen(
					SavingWorldView.retainingScene()
						? ClientUi.savingLevel()
						: new TranslationTextComponent(phase.translationKey()),
					(Runnable) null
				)
			);
		}
		return true;
	}

	public static void onScreenChanging(@Nullable final Screen screen) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (screen instanceof ConnectingScreen) {
			if (screen == connectionScreen) return;
			onDisconnected();
			connectionScreen = screen;
			NoLoadingScreenConfig.beginTransition();
			initialRemoteJoin = true;
			activeScenario = LoadingScenario.MULTIPLAYER_JOIN_SERVER;
			if (NoLoadingScreenConfig.effective().multiplayerJoin()) {
				suppressedConnectScreen = (ConnectingScreen) screen;
				connectPlaceholderAttempted = false;
				beginTimeline("Remote server connection started");
				enterPhase(JoinPhase.CONFIGURING);
				tryConnectPlaceholder();
			}
			return;
		}
		if (resourcePreparation && screen != null && screen != resourceScreen
			&& !(screen instanceof WorldLoadProgressScreen
				|| screen instanceof DownloadTerrainScreen
				|| screen instanceof WorkingScreen
				|| screen instanceof DirtMessageScreen
				|| ScreenTransitions.isLocalScreen(screen))) {
			onDisconnected(screen instanceof DisconnectedScreen
				|| screen instanceof AlertScreen
				|| screen instanceof MainMenuScreen
				|| screen instanceof MultiplayerScreen);
			return;
		}
		if (screen instanceof DisconnectedScreen
			|| screen instanceof AlertScreen
			|| screen instanceof MainMenuScreen
			|| screen instanceof MultiplayerScreen) {
			onDisconnected();
		}
	}

	public static boolean placeholderActive() {
		return PlaceholderWorld.active();
	}

	public static boolean isLoading() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		return PlaceholderWorld.active()
			|| acceleratesLoading() && (phase != JoinPhase.NONE || holdActive);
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
		if (!acceleratesLoading()) return false;
		if (isLocalGame(client)) return true;
		return client.player != null
			&& client.player == positionedPlayer
			&& client.level != null
			&& client.player.level == client.level
			&& hasPlayerChunk(client.level, client.player);
	}

	public static ITextComponent blockedMessage(final boolean command) {
		return new TranslationTextComponent(
			command ? "noloadingscreen.message.commandBlocked" : "noloadingscreen.message.chatBlocked"
		).withStyle(TextFormatting.RED);
	}

	public static boolean blockOutgoingMessage(final boolean command) {
		if (!isLoading()) return false;
		ClientUi.systemMessage(Minecraft.getInstance(), blockedMessage(command));
		return true;
	}

	private static void completeJoinWhenReady() {
		if (!NoLoadingScreenConfig.transitionActive()) return;
		if (PlaceholderWorld.active()) return;
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || client.player.level != client.level) return;

		boolean accelerated = acceleratesLoading();
		if (!levelReadySeen) {
			if (accelerated || resourcePreparation || ClientUi.screen(client) instanceof DownloadTerrainScreen
				|| ClientUi.screen(client) instanceof WorldLoadProgressScreen) return;
			if (!hasPlayerChunk(client.level, client.player)) return;
		}
		if (initialRemoteJoin) {
			if (acceleratesLoading()) {
				if (!canReleaseTerrain()) return;
			} else if (!hasPlayerChunk(client.level, client.player)) {
				return;
			}
			initialRemoteJoin = false;
			remoteWorldJoined = true;
		} else {
			if (!hasPlayerChunk(client.level, client.player)) return;
		}

		clearOverlay();
		loadStartMs = -1L;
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

	public static ITextComponent vanillaLoadingMessage() {
		if (suppressedConnectScreen != null) {
			ITextComponent status = ((ConnectingScreenAccessor) suppressedConnectScreen).nls$status();
			if (status != null) return status;
		}
		if (resourceScreen != null) return resourceScreen.getTitle();
		return new TranslationTextComponent("multiplayer.downloadingTerrain");
	}

	@Nullable
	public static TrackingChunkStatusListener overlayTracker() {
		TrackingChunkStatusListener tracker = overlayTracker;
		if (tracker == null) return null;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (!config.showsOverlay(activeScenario)) return null;

		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null) {
			return PlaceholderWorld.active() ? tracker : null;
		}
		if (!PlaceholderWorld.active()
			&& levelReadySeen
			&& hasPlayerChunk(minecraft.level, minecraft.player)) {
			clearOverlay();
			return null;
		}
		return tracker;
	}

	public static boolean shouldDrawOverlay() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		if (SavingWorldView.retainingScene()) return SavingWorldView.visible();
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (!config.showsOverlay(activeScenario)) return false;
		return PlaceholderWorld.active() || overlayTracker() != null;
	}

	private static void clearOverlay() {
		overlayTracker = null;
	}

	private static void clearHold() {
		holdActive = false;
		heldPlayer = null;
		holdPos = Vector3d.ZERO;
	}

	public static void onPlayerPositionReceived() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		Minecraft client = Minecraft.getInstance();
		ClientPlayerEntity player = client.player;
		if (player != null && player != positionedPlayer && acceleratesLoading() && !WorldPreload.isPromotedSession()) {
			PlaceholderVisuals.resetView(player);
		}
		positionedPlayer = player;
		if (player != null) {
			if (acceleratesLoading() && client.level != null && !hasPhysicalPlayerChunk(client.level, player)) {
				holdActive = true;
				heldPlayer = player;
				holdPos = player.position();
				player.setOnGround(false);
			}
		}
		CapeContinuity.restore(positionedPlayer, true);
		if (holdActive && player != null && player == heldPlayer) {
			holdPos = player.position();
		}
		if (acceleratesLoading() && client.level != null && ClientUi.screen(client) instanceof DownloadTerrainScreen) {
			ClientUi.setScreen(client, null);
		}
		completeJoinWhenReady();
	}

	private static boolean shouldHold(final ClientPlayerEntity player) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		if (!holdActive) return false;
		ClientWorld level = Minecraft.getInstance().level;
		if (!NoLoadingScreenConfig.effective().enabled
			|| player != heldPlayer
			|| level == null
			|| player.level != level
			|| player.isPassenger()) {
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
		ClientPlayerEntity player = client.player;
		if (player == null || client.level == null || player.level != client.level) return;
		if (!hasPlayerChunk(client.level, player) || player.tickCount == 0) {
			PlaceholderVisuals.resetView(player);
		}
	}

	public static boolean beforePlayerTick(final ClientPlayerEntity player) {
		if (!acceleratesLoading()) return false;
		Minecraft client = Minecraft.getInstance();
		if (!PlaceholderWorld.owns(player) && !WorldPreload.isPromotedSession() && client.level != null && !canReleaseTerrain()) {
			PlaceholderVisuals.followView(player, 0.0, 0.0);
			return true;
		}
		return false;
	}

	public static void beforePlayerAiStep(final ClientPlayerEntity player) {
		if (shouldHold(player)) player.setOnGround(false);
	}

	public static void onPlayerAiStep(final ClientPlayerEntity player) {
		if (ReplayCompatibility.isReplayPlaybackActive()) return;
		if (!shouldHold(player)) return;
		player.setDeltaMovement(Vector3d.ZERO);
		player.setPos(holdPos.x, holdPos.y, holdPos.z);
		player.setOnGround(false);
		player.fallDistance = 0.0F;
	}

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
		return minecraft != null && (minecraft.isLocalServer() || minecraft.getSingleplayerServer() != null);
	}

	private static boolean hasPhysicalPlayerChunk(@Nullable final ClientWorld level, @Nullable final ClientPlayerEntity player) {
		if (level == null || player == null) return false;
		int cx = MathHelper.floor(player.getX()) >> 4;
		int cz = MathHelper.floor(player.getZ()) >> 4;
		return LevelAccess.hasChunk(level, cx, cz);
	}

	private static boolean hasPlayerChunk(@Nullable final ClientWorld level, @Nullable final ClientPlayerEntity player) {
		if (level == null || player == null) return false;
		int cx = MathHelper.floor(player.getX()) >> 4;
		int cz = MathHelper.floor(player.getZ()) >> 4;
		return LevelAccess.hasChunk(level, cx, cz) && !WorldPreload.isUnverifiedSeed(cx, cz);
	}
}
