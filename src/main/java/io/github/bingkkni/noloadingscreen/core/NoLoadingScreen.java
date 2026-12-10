package io.github.bingkkni.noloadingscreen.core;

import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.mixin.ConnectScreenAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PendingConnectionAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.ServerReconfigScreenAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.ClientReadiness;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.ImmersivePlatform;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.netty.channel.ChannelFuture;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.server.WorldStem;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Coordinates singleplayer loading scenes, immersive staging, and multiplayer continuity. */
public final class NoLoadingScreen {
	public static final String MOD_ID = "noloadingscreen";
	public static final Logger LOGGER = LoggerFactory.getLogger("NoLoadingScreen");

	private static LoadingScenario activeScenario = LoadingScenario.NONE;

	private static long loadStartMs = -1L;
	private static boolean gateReleased;

	private static boolean holdActive;
	private static @Nullable LocalPlayer heldPlayer;
	private static Vec3 holdPos = Vec3.ZERO;
	private static boolean forcingLoadingPackets;

	/** True while the current remote connection is still completing its initial world entry. */
	private static boolean initialRemoteJoin;

	/** True after the current remote connection has completed its initial world entry. */
	private static boolean remoteWorldJoined;

	private static @Nullable LocalPlayer positionedPlayer;

	private static long timelineStart = -1L;
	private static long timelineLast = -1L;

	private static @Nullable LevelLoadTracker overlayTracker;
	private static boolean levelReadySeen;
	private static long clientReadyAtMs = -1L;

	private static JoinPhase phase = JoinPhase.NONE;
	private static long phaseStartMs = -1L;
	private static long joinStartMs = -1L;
	private static final Map<JoinPhase, Long> phaseTimes = new EnumMap<JoinPhase, Long>(JoinPhase.class);

	private static @Nullable ServerReconfigScreen suppressedConfigScreen;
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

	// --- Phases ---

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
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null) return;
		NoLoadingScreenConfig.beginTransition();
		activeScenario = LoadingScenario.SINGLEPLAYER_LOAD_WORLD;
		resourcePreparation = true;
		preparationCancelled = false;
		resourceScreen = ClientUi.screen(minecraft);
		resourcePlaceholderAttempted = false;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		ImmersiveLoading.reset();
		WorldPreload.reset();
		if (!config.singleplayerLoadWorld()) return;
		if (config.singleplayerImmersive()) {
			WorldPreload.begin(access, levelDataTag);
		}
		enterPhase(JoinPhase.PREPARING_RESOURCES);
		tryResourcePlaceholder();
	}

	/** Includes vanilla preparation, whose policy must survive the empty-session boot handoff. */
	public static boolean preparingWorld() {
		return resourcePreparation;
	}

	public static boolean preparingResources() {
		return preparingWorld() && NoLoadingScreenConfig.effective().singleplayerLoadWorld();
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
		if (preparingResources() && !resourcePlaceholderAttempted && PlaceholderRegistries.ready() != null) {
			resourcePlaceholderAttempted = true;
			if (WorldPreload.hasTarget()) {
				return;
			}
			RegistryAccess.Frozen registries = PlaceholderRegistries.ready();
			if (registries != null) {
				PlaceholderWorld.synthesise(registries, null, null, null, new Vec3(0.5, 80.0, 0.5), 0.0F, 0.0F, true);
			}
		}
	}

	public static void onSingleplayerLoadStart(final RegistryAccess.Frozen registries, final LevelLoadingScreen screen) {
		onSingleplayerLoadStart(registries, null, screen);
	}

	public static void onSingleplayerLoadStartWithStem(final WorldStem stem, final LevelLoadingScreen screen) {
		onSingleplayerLoadStart(stem.registries().compositeAccess(), stem, screen);
	}

	private static void onSingleplayerLoadStart(
		final RegistryAccess.Frozen registries,
		final @Nullable WorldStem stem,
		final LevelLoadingScreen screen
	) {
		NoLoadingScreenConfig.continueTransition();
		activeScenario = LoadingScenario.SINGLEPLAYER_LOAD_WORLD;
		resourcePreparation = false;
		preparationCancelled = false;
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		ImmersiveLoading.reset();
		if (!config.singleplayerLoadWorld()) {
			WorldPreload.reset();
			return;
		}
		if (!config.singleplayerImmersive()) {
			WorldPreload.reset();
		}
		enterPhase(JoinPhase.SERVER_BOOT);
		overlayTracker = LoadingHud.trackerOf(screen);
		levelReadySeen = false;
		LoadingHud.resetSmoothing();
		if (config.singleplayerImmersive() && WorldPreload.hasTarget() && stem != null) {
			PlaceholderWorld.uninstall();
			if (WorldPreload.tryInstallFromWorldStem(stem)) {
				markTimeline("Promotable preload world installed");
				return;
			}
		}
		if (PlaceholderWorld.active()) {
			markTimeline("Early placeholder retained");
			return;
		}
		if (PlaceholderWorld.synthesise(registries, null, null, null, new Vec3(0.5, 80.0, 0.5), 0.0F, 0.0F, true)) {
			markTimeline("Placeholder installed");
		}
	}

	// --- Initial multiplayer join & server reconfiguration ---

	private static void tryConnectPlaceholder() {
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
		if (PlaceholderWorld.synthesise(registries, null, null, null, new Vec3(0.5, 80.0, 0.5), 0.0F, 0.0F, dismissCurrent)) {
			markTimeline("Initial server join placeholder installed");
		}
	}

	public static boolean hidesConnectScreen(final @Nullable Screen screen) {
		return screen != null
			&& screen == suppressedConnectScreen
			&& NoLoadingScreenConfig.effective().multiplayerJoin();
	}

	public static boolean hasActiveConfigOrPlayProtocol(final Minecraft minecraft) {
		if (minecraft.getConnection() != null) return true;
		ConnectScreen connect = suppressedConnectScreen;
		if (connect != null) {
			Connection conn = ((ConnectScreenAccessor) connect).nls$connection();
			if (conn != null) {
				PacketListener listener = conn.getPacketListener();
				if (listener instanceof ClientConfigurationPacketListener || listener instanceof ClientGamePacketListener) {
					return true;
				}
			}
		}
		Connection pending = ((PendingConnectionAccessor) minecraft).nls$pendingConnection();
		if (pending != null) {
			PacketListener listener = pending.getPacketListener();
			return listener instanceof ClientConfigurationPacketListener || listener instanceof ClientGamePacketListener;
		}
		return false;
	}

	/** Captures the outgoing world before vanilla clears client level fields. */
	public static void onConfigurationStarting() {
		NoLoadingScreenConfig.continueTransition();
		if (activeScenario == LoadingScenario.NONE) {
			activeScenario = LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD;
		}
		if (!acceleratesLoading()) return;
		beginTimeline("Server configuration started");
		enterPhase(JoinPhase.CONFIGURING);

		outgoing = OutgoingWorld.capture();
		if (outgoing != null) TransferHud.retain();
	}

	/** Keeps render engines attached across teardown when the outgoing world will be adopted. */
	public static boolean shouldKeepEnginesForAdoption() {
		return outgoing != null || PlaceholderWorld.active() && suppressedConfigScreen != null;
	}

	public static void retireOutgoingLightQueue(final @Nullable ClientLevel level) {
		if (level != null && (outgoing != null && outgoing.level() == level || SavingWorldView.retains(level))) {
			((RetainedLightQueue) level).nls$retireLightQueue();
		}
	}

	/** Keeps an active placeholder across repeated reconfigurations and refreshes the suppressed screen. */
	public static void onClientLevelClearing(final Screen screen) {
		boolean retainPlaceholder = acceleratesLoading()
			&& screen instanceof ServerReconfigScreen
			&& Minecraft.getInstance().level == null
			&& PlaceholderWorld.active();
		resetLevelReadiness();
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		releaseSuppressedConfigScreen(false);
		if (!retainPlaceholder) PlaceholderWorld.uninstall();
		if ((outgoing != null || retainPlaceholder) && screen instanceof ServerReconfigScreen) {
			suppressedConfigScreen = (ServerReconfigScreen) screen;
		}
	}

	/** Adopts the captured world once vanilla finishes tearing down the old level. */
	public static void onConfigurationStarted() {
		OutgoingWorld snapshot = outgoing;
		outgoing = null;
		if (snapshot == null && !PlaceholderWorld.active()) return;

		Minecraft minecraft = Minecraft.getInstance();
		Screen screen = ClientUi.screen(minecraft);
		if (screen instanceof ServerReconfigScreen) {
			suppressedConfigScreen = (ServerReconfigScreen) screen;
		}

		if (snapshot == null) {
			try {
				PlaceholderWorld.restoreView(screen instanceof ServerReconfigScreen);
				markTimeline("Placeholder retained across server reconfiguration");
			} catch (Throwable failure) {
				PlaceholderWorld.onRenderFailed(failure);
			}
			return;
		}

		if (!snapshot.install(screen instanceof ServerReconfigScreen)) {
			minecraft.mouseHandler.releaseMouse();
			KeyMapping.releaseAll();
			SceneRenderer.setLevel(minecraft, null);
			minecraft.particleEngine.setLevel(null);
			minecraft.gameRenderer.setLevel(null);
			minecraft.setCameraEntity(null);
			return;
		}

		markTimeline("Outgoing world retained");
	}

	public static void onConfigurationFinished() {
		if (phase == JoinPhase.CONFIGURING || phase == JoinPhase.SERVER_BOOT) {
			enterPhase(JoinPhase.WAITING_WORLD);
		}
	}

	public static void onLoginStart() {
		onLoginStart(null);
	}

	public static void onLoginStart(final @Nullable ClientboundLoginPacket packet) {
		NoLoadingScreenConfig.continueTransition();
		resourcePreparation = false;
		preparationCancelled = false;
		Minecraft minecraft = Minecraft.getInstance();
		TransferHud.worldArriving(minecraft);
		boolean local = isLocalGame(minecraft);
		initialRemoteJoin = !local && !remoteWorldJoined;
		if (local) {
			activeScenario = LoadingScenario.SINGLEPLAYER_LOAD_WORLD;
			if (!NoLoadingScreenConfig.effective().singleplayerImmersive()) {
				ImmersiveLoading.reset();
			}
		} else if (initialRemoteJoin) {
			activeScenario = LoadingScenario.MULTIPLAYER_JOIN_SERVER;
			ImmersiveLoading.reset();
		} else {
			activeScenario = LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD;
			ImmersiveLoading.reset();
		}
		clearMirroredLoginConnection(minecraft);
		suppressedConnectScreen = null;
		connectPlaceholderAttempted = false;
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		releaseSuppressedConfigScreen(false);
		outgoing = null;
		if (local && packet != null && WorldPreload.tryBeginPromotion(packet)) {
			return;
		}
		PlaceholderWorld.captureCape();
		WorldPreload.prepareHandoff();
		PlaceholderWorld.uninstall();
	}

	public static void onRespawnStarting(final boolean dimensionChanged) {
		NoLoadingScreenConfig.beginTransition();
		Minecraft minecraft = Minecraft.getInstance();
		ImmersiveLoading.reset();
		WorldPreload.reset();
		if (isLocalGame(minecraft)) {
			activeScenario = dimensionChanged
				? LoadingScenario.SINGLEPLAYER_NEW_DIMENSION
				: LoadingScenario.SINGLEPLAYER_LOAD_WORLD;
		} else {
			activeScenario = LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD;
		}
	}

	public static void onLevelTornDown() {
		resetLevelReadiness();
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		releaseSuppressedConfigScreen(false);
		PlaceholderWorld.uninstall();
	}

	private static void resetLevelReadiness() {
		positionedPlayer = null;
		loadStartMs = -1L;
		gateReleased = false;
		forcingLoadingPackets = false;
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
		ImmersiveLoading.reset();
		WorldPreload.reset();
		TransferHud.disconnect();
		CapeContinuity.clear();
		LocalSkinContinuity.clear();
		activeScenario = LoadingScenario.NONE;
		initialRemoteJoin = false;
		remoteWorldJoined = false;
		suppressedConnectScreen = null;
		connectPlaceholderAttempted = false;
		ServerReconfigScreen screen = suppressedConfigScreen;
		if (screen != null) {
			Connection connection = ((ServerReconfigScreenAccessor) screen).nls$connection();
			if (connection.isConnected()) {
				connection.disconnect(ConnectScreen.ABORT_CONNECTION);
			}
		}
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
				ChannelFuture future = accessor.nls$channelFuture();
				if (future != null) {
					future.cancel(true);
					accessor.nls$setChannelFuture(null);
				}
				Connection connection = accessor.nls$connection();
				if (connection != null) {
					connection.disconnect(ConnectScreen.ABORT_CONNECTION);
				}
			}
		}
		onDisconnected();
		ClientUi.setScreen(minecraft, parent != null ? parent : new TitleScreen());
	}

	private static void releaseSuppressedConfigScreen(final boolean remount) {
		ServerReconfigScreen screen = suppressedConfigScreen;
		suppressedConfigScreen = null;
		if (!remount || screen == null) return;

		ServerReconfigScreen replacement = new ServerReconfigScreen(
			screen.getTitle(), ((ServerReconfigScreenAccessor) screen).nls$connection());
		ClientUi.setScreen(Minecraft.getInstance(), replacement);
		((ServerReconfigScreenAccessor) replacement).nls$disconnectButton().active = true;
		suppressedConfigScreen = replacement;
	}

	public static void onPlaceholderFailed() {
		ImmersiveLoading.reset();
		WorldPreload.reset();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null
			|| (ClientUi.screen(minecraft) != null && !(ClientUi.screen(minecraft) instanceof LoadingPauseScreen))) {
			return;
		}
		if (suppressedConfigScreen != null) {
			releaseSuppressedConfigScreen(true);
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

	public static @Nullable Screen waitingScreen() {
		if (SavingWorldView.saving()) return new GenericMessageScreen(ClientUi.savingLevel());
		if (suppressedConfigScreen != null) return suppressedConfigScreen;
		if (suppressedConnectScreen != null) return suppressedConnectScreen;
		if (resourceScreen != null) return resourceScreen;
		return overlayTracker == null ? null : new LevelLoadingScreen(overlayTracker, LevelLoadingScreen.Reason.OTHER);
	}

	public static void tickPlaceholder() {
		Minecraft minecraft = Minecraft.getInstance();
		tryResourcePlaceholder();
		tryConnectPlaceholder();
		tickSuppressedConnect(minecraft);
		WorldPreload.pump(minecraft);
		ImmersiveLoading.tick();
		completeJoinWhenReady();
		ServerReconfigScreen screen = suppressedConfigScreen;
		if (screen != null) {
			if (minecraft.level != null) {
				releaseSuppressedConfigScreen(false);
			} else if (ClientUi.screen(minecraft) != screen) {
				screen.tick();
			}
		}

		try {
			PlaceholderWorld.tick();
		} catch (Throwable failure) {
			PlaceholderWorld.onRenderFailed(failure);
		}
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
		if (!PlaceholderWorld.active()) return false;
		if (ClientUi.screen(minecraft) != null) return true;
		if (suppressedConfigScreen != null) {
			ClientUi.setScreen(
				minecraft,
				new LoadingPauseScreen(
					suppressedConfigScreen.getTitle(),
					((ServerReconfigScreenAccessor) suppressedConfigScreen).nls$connection()
				)
			);
		} else if (suppressedConnectScreen != null) {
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
					SavingWorldView.visible() ? ClientUi.savingLevel() : Component.translatable(phase.translationKey()),
					(Runnable) null
				)
			);
		}
		return true;
	}

	public static void onScreenChanging(final @Nullable Screen screen) {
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
			&& !(screen instanceof LevelLoadingScreen || ScreenTransitions.isLocalScreen(screen))) {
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
		return PlaceholderWorld.active()
			|| ImmersiveLoading.active()
			|| acceleratesLoading() && (phase != JoinPhase.NONE || holdActive);
	}

	/** Evaluates the scenario captured at entry, including entries using vanilla loading. */
	public static boolean acceleratesLoading() {
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (activeScenario != LoadingScenario.NONE) return config.accelerates(activeScenario);
		Minecraft minecraft = Minecraft.getInstance();
		return isLocalGame(minecraft) ? config.singleplayerLoadWorld()
			: initialRemoteJoin ? config.multiplayerJoin() : config.multiplayerTransfer();
	}

	public static boolean canReleaseTerrain() {
		if (ImmersiveLoading.active()) return false;
		Minecraft client = Minecraft.getInstance();
		if (!acceleratesLoading()) return false;
		if (isLocalGame(client)) return true;
		return client.player != null
			&& client.player == positionedPlayer
			&& client.level != null
			&& client.player.level() == client.level
			&& hasPlayerChunk(client.level, client.player);
	}

	public static boolean canRevealConfigScreen() {
		return suppressedConfigScreen != null;
	}

	public static Component blockedMessage(final boolean command) {
		return Component.translatable(
			command ? "noloadingscreen.message.commandBlocked" : "noloadingscreen.message.chatBlocked"
		).withStyle(ChatFormatting.RED);
	}

	public static boolean blockOutgoingMessage(final boolean command) {
		if (!isLoading()) return false;
		ClientUi.systemMessage(Minecraft.getInstance(), blockedMessage(command));
		return true;
	}

	// --- World loading ---

	public static void onLoadStart(final LevelLoadTracker tracker) {
		NoLoadingScreenConfig.continueTransition();
		if (activeScenario == LoadingScenario.NONE) {
			activeScenario = isLocalGame(Minecraft.getInstance()) ? LoadingScenario.SINGLEPLAYER_LOAD_WORLD
				: initialRemoteJoin ? LoadingScenario.MULTIPLAYER_JOIN_SERVER : LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD;
		}
		resetLevelReadiness();
		if (!acceleratesLoading()) return;
		LoadingWork.worldArriving();
		loadStartMs = ClientRuntime.millis();
		overlayTracker = tracker;
		LoadingHud.resetSmoothing();
		enterPhase(JoinPhase.RECEIVING_CHUNKS);
		markTimeline("Waiting for world data");
	}

	public static void onWaitingForNewLevel() {
		if (!acceleratesLoading()) return;

		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null) PlaceholderVisuals.resetView(minecraft.player);
		CapeContinuity.restore(minecraft.player, false);
		if (minecraft.level != null && ClientUi.screen(minecraft) instanceof LevelLoadingScreen) {
			markTimeline("Terrain screen dismissed");
			ClientUi.setScreen(minecraft, null);
		}
	}

	public static void onLoadingPacketsReceived() {
		if (!forcingLoadingPackets && acceleratesLoading()) {
			markTimeline("Server chunk stream started");
		}
	}

	/** Advances singleplayer readiness early (unless immersive staging is active) and releases multiplayer gates once ready. */
	public static void onTrackerTick(final LevelLoadTracker tracker) {
		if (!acceleratesLoading()) return;
		if (overlayTracker == null) overlayTracker = tracker;
		if (ImmersiveLoading.active()) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (isLocalGame(minecraft)) {
			forcingLoadingPackets = true;
			try {
				tracker.loadingPacketsReceived();
			} finally {
				forcingLoadingPackets = false;
			}
			LevelAccess.release(tracker);
		} else if (canReleaseTerrain()) {
			LevelAccess.release(tracker);
		}
	}

	/** Invoked when ImmersiveLoading finishes Stage 7 and hands movement and protocol readiness back. */
	public static void onImmersiveCompleted(final LocalPlayer player) {
		clearHold();
		LevelLoadTracker tracker = overlayTracker;
		if (tracker != null) {
			forcingLoadingPackets = true;
			try {
				tracker.loadingPacketsReceived();
			} finally {
				forcingLoadingPackets = false;
			}
			LevelAccess.release(tracker);
		}
		if (player != null) {
			ImmersivePlatform.sendAuthoritativePosition(player);
		}
		completeJoinWhenReady();
	}

	/** Invoked when vanilla's readiness gate opens early; holds singleplayer physics until the chunk arrives. */
	public static void onGateReleased() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;
		boolean chunkPresent = !ImmersiveLoading.active()
			&& player != null
			&& level != null
			&& hasPlayerChunk(level, player);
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

	public static void onLevelReady() {
		if (ImmersiveLoading.active()) return;
		levelReadySeen = true;
		if (loadStartMs < 0L) {
			completeJoinWhenReady();
			return;
		}

		clientReadyAtMs = ClientRuntime.millis();
		loadStartMs = -1L;
		LoadingWork.worldArriving();
		markTimeline("Player entered the world");
		completeJoinWhenReady();
	}

	private static void completeJoinWhenReady() {
		if (!NoLoadingScreenConfig.transitionActive()) return;
		if (PlaceholderWorld.active() || ImmersiveLoading.active() || !levelReadySeen) return;
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || client.player.level() != client.level) return;

		boolean accelerated = acceleratesLoading();
		if (initialRemoteJoin) {
			if (acceleratesLoading()) {
				if (!canReleaseTerrain()) return;
			} else if (!ClientReadiness.loaded(client.player)) {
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
		connectionScreen = null;
		NoLoadingScreenConfig.endTransition();
	}

	public static Component vanillaLoadingMessage() {
		if (suppressedConfigScreen != null) return suppressedConfigScreen.getTitle();
		if (suppressedConnectScreen != null) return suppressedConnectScreen.getTitle();
		if (resourceScreen != null) return resourceScreen.getTitle();
		return Component.translatable("multiplayer.downloadingTerrain");
	}

	public static @Nullable LevelLoadTracker overlayTracker() {
		LevelLoadTracker tracker = overlayTracker;
		if (tracker == null) return null;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (!config.enabled || !config.loadingOverlay) return null;

		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null) {
			return PlaceholderWorld.active() ? tracker : null;
		}
		if (!PlaceholderWorld.active()
			&& !ImmersiveLoading.active()
			&& levelReadySeen
			&& hasPlayerChunk(minecraft.level, minecraft.player)) {
			clearOverlay();
			return null;
		}
		return tracker;
	}

	public static boolean shouldDrawOverlay() {
		NoLoadingScreenConfig config = NoLoadingScreenConfig.effective();
		if (!config.enabled || !config.loadingOverlay) return false;
		return PlaceholderWorld.active()
			|| ImmersiveLoading.active()
			|| WorldPreload.active()
			|| preparingResources()
			|| overlayTracker() != null;
	}

	private static void clearOverlay() {
		overlayTracker = null;
	}

	private static void clearHold() {
		holdActive = false;
		heldPlayer = null;
		holdPos = Vec3.ZERO;
	}

	public static void onPlayerPositionReceived() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && player != positionedPlayer && acceleratesLoading()) {
			PlaceholderVisuals.resetView(player);
		}
		positionedPlayer = player;
		if (player != null) {
			ImmersiveLoading.onPlayerPosition(player);
			if (ImmersiveLoading.active()) {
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
	}

	private static boolean shouldHold(final LocalPlayer player) {
		if (ImmersiveLoading.active() && !PlaceholderWorld.owns(player)) {
			if (heldPlayer != player) {
				holdActive = true;
				heldPlayer = player;
				holdPos = player.position();
			}
			return true;
		}
		if (!holdActive) return false;
		ClientLevel level = Minecraft.getInstance().level;
		if (!NoLoadingScreenConfig.effective().enabled || player != heldPlayer || level == null
			|| player.level() != level || player.isPassenger()) {
			clearHold();
			return false;
		}
		ChunkPos holdChunk = new ChunkPos(Mth.floor(holdPos.x) >> 4, Mth.floor(holdPos.z) >> 4);
		if (LevelAccess.hasChunk(level, holdPos) && !WorldPreload.isUnverifiedSeed(holdChunk)) {
			clearHold();
			markTimeline("Player chunk received; normal physics resumed");
			return false;
		}
		return true;
	}

	public static void beforePlayerRender() {
		if (!acceleratesLoading() || PlaceholderWorld.active()) return;
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null || client.level == null || player.level() != client.level) return;
		if (ImmersiveLoading.active() || !ClientReadiness.loaded(player) || player.tickCount == 0) {
			PlaceholderVisuals.resetView(player);
		}
	}

	public static boolean beforePlayerTick(final LocalPlayer player) {
		if (!acceleratesLoading()) return false;
		if (ImmersiveLoading.active() && !PlaceholderWorld.owns(player)) {
			player.avatarState().tick(player.position(), Vec3.ZERO);
			PlaceholderVisuals.followView(player, 0.0, 0.0);
			return true;
		}
		if (!ClientReadiness.loaded(player)) {
			player.avatarState().tick(player.position(), Vec3.ZERO);
			PlaceholderVisuals.followView(player, 0.0, 0.0);
		}
		return false;
	}

	public static void beforePlayerAiStep(final LocalPlayer player) {
		if (shouldHold(player)) player.setOnGround(false);
	}

	public static void onPlayerAiStep(final LocalPlayer player) {
		if (!shouldHold(player)) return;
		player.setDeltaMovement(Vec3.ZERO);
		player.setPos(holdPos.x, holdPos.y, holdPos.z);
		player.setOnGround(false);
		player.resetFallDistance();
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
