package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.mixin.ServerReconfigScreenAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.ClientReadiness;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Coordinates singleplayer loading scenes and multiplayer server-switch continuity. */
public final class NoLoadingScreen {
	public static final String MOD_ID = "noloadingscreen";
	public static final Logger LOGGER = LoggerFactory.getLogger("NoLoadingScreen");

	private static long loadStartMs = -1L;
	private static boolean gateReleased;

	private static boolean holdActive;
	private static @Nullable LocalPlayer heldPlayer;
	private static Vec3 holdPos = Vec3.ZERO;
	private static boolean forcingLoadingPackets;

	/** First remote server join stays on vanilla connect/loading screens and readiness checks. */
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
	private static final Map<JoinPhase, Long> phaseTimes = new EnumMap<>(JoinPhase.class);

	private static @Nullable ServerReconfigScreen suppressedConfigScreen;
	private static @Nullable Screen resourceScreen;
	private static boolean resourcePlaceholderAttempted;
	private static @Nullable OutgoingWorld outgoing;

	private NoLoadingScreen() {}

	public static void initialize() {
		NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
		LOGGER.info("NoLoadingScreen ready (enabled={})", config.enabled);
	}

	// --- Phases ---

	public static JoinPhase phase() {
		return phase;
	}

	private static void enterPhase(final JoinPhase next) {
		if (phase == next || !NoLoadingScreenConfig.get().enabled) return;

		long now = ClientRuntime.millis();
		if (phase != JoinPhase.NONE && phaseStartMs >= 0L) {
			phaseTimes.merge(phase, now - phaseStartMs, Long::sum);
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
			phaseTimes.merge(phase, now - phaseStartMs, Long::sum);
		}
		long total = now - joinStartMs;
		for (Map.Entry<JoinPhase, Long> entry : phaseTimes.entrySet()) {
			LOGGER.info(
				"{} took {}ms.",
				entry.getKey().name().toLowerCase(Locale.ROOT).replace('_', ' '),
				entry.getValue()
			);
		}
		LOGGER.info("Total loading time: {}ms.", total);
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
		Minecraft minecraft = Minecraft.getInstance();
		if (!NoLoadingScreenConfig.get().enabled || minecraft.level != null) return;
		resourceScreen = ClientUi.screen(minecraft);
		resourcePlaceholderAttempted = false;
		enterPhase(JoinPhase.PREPARING_RESOURCES);
		tryResourcePlaceholder();
	}

	public static boolean preparingResources() {
		return resourceScreen != null && NoLoadingScreenConfig.get().enabled;
	}

	public static void tryResourcePlaceholder() {
		if (preparingResources() && !resourcePlaceholderAttempted && PlaceholderRegistries.ready() != null) {
			resourcePlaceholderAttempted = true;
			RegistryAccess.Frozen registries = PlaceholderRegistries.ready();
			if (registries != null) {
				PlaceholderWorld.synthesise(registries, null, null, null, new Vec3(0.5, 80.0, 0.5), 0.0F, 0.0F, true);
			}
		}
	}

	public static void onSingleplayerLoadStart(final RegistryAccess.Frozen registries, final LevelLoadingScreen screen) {
		if (!NoLoadingScreenConfig.get().enabled) return;
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		enterPhase(JoinPhase.SERVER_BOOT);
		overlayTracker = LoadingHud.trackerOf(screen);
		levelReadySeen = false;
		LoadingHud.resetSmoothing();
		if (PlaceholderWorld.active()) {
			markTimeline("Early placeholder retained");
			return;
		}
		if (PlaceholderWorld.synthesise(registries, null, null, null, new Vec3(0.5, 80.0, 0.5), 0.0F, 0.0F, true)) {
			markTimeline("Placeholder installed");
		}
	}

	// --- Multiplayer reconfiguration ---

	/** Captures the outgoing world before vanilla clears client level fields. */
	public static void onConfigurationStarting() {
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
		if ((outgoing != null || retainPlaceholder) && screen instanceof ServerReconfigScreen reconfigScreen) {
			suppressedConfigScreen = reconfigScreen;
		}
	}

	/** Adopts the captured world once vanilla finishes tearing down the old level. */
	public static void onConfigurationStarted() {
		OutgoingWorld snapshot = outgoing;
		outgoing = null;
		if (snapshot == null && !PlaceholderWorld.active()) return;

		Minecraft minecraft = Minecraft.getInstance();
		Screen screen = ClientUi.screen(minecraft);
		if (screen instanceof ServerReconfigScreen reconfigScreen) {
			suppressedConfigScreen = reconfigScreen;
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
		Minecraft minecraft = Minecraft.getInstance();
		TransferHud.worldArriving(minecraft);
		initialRemoteJoin = !isLocalGame(minecraft) && !remoteWorldJoined;
		resourceScreen = null;
		resourcePlaceholderAttempted = false;
		releaseSuppressedConfigScreen(false);
		outgoing = null;
		PlaceholderWorld.captureCape();
		PlaceholderWorld.uninstall();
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
		TransferHud.disconnect();
		CapeContinuity.clear();
		LocalSkinContinuity.clear();
		initialRemoteJoin = false;
		remoteWorldJoined = false;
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
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null
			|| (ClientUi.screen(minecraft) != null && !(ClientUi.screen(minecraft) instanceof LoadingPauseScreen))) {
			return;
		}
		if (suppressedConfigScreen != null) {
			releaseSuppressedConfigScreen(true);
			return;
		}
		Screen fallback = waitingScreen();
		if (fallback != null) ClientUi.setScreen(minecraft, fallback);
	}

	public static @Nullable Screen waitingScreen() {
		if (SavingWorldView.saving()) return new GenericMessageScreen(ClientUi.savingLevel());
		if (suppressedConfigScreen != null) return suppressedConfigScreen;
		if (resourceScreen != null) return resourceScreen;
		return overlayTracker == null ? null : new LevelLoadingScreen(overlayTracker, LevelLoadingScreen.Reason.OTHER);
	}

	public static void tickPlaceholder() {
		Minecraft minecraft = Minecraft.getInstance();
		tryResourcePlaceholder();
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
			onDisconnected();
			initialRemoteJoin = true;
			return;
		}
		if (resourceScreen != null && screen != null && screen != resourceScreen
			&& !(screen instanceof LevelLoadingScreen || ScreenTransitions.isLocalScreen(screen))) {
			onDisconnected();
			return;
		}
		if (screen instanceof DisconnectedScreen || screen instanceof TitleScreen || screen instanceof JoinMultiplayerScreen) {
			onDisconnected();
		}
	}

	public static boolean placeholderActive() {
		return PlaceholderWorld.active();
	}

	public static boolean isLoading() {
		return PlaceholderWorld.active() || acceleratesLoading() && (phase != JoinPhase.NONE || holdActive);
	}

	/** Active for singleplayer and subsequent multiplayer transfers; false during initial remote joins. */
	public static boolean acceleratesLoading() {
		if (!NoLoadingScreenConfig.get().enabled) return false;
		Minecraft minecraft = Minecraft.getInstance();
		return isLocalGame(minecraft) || !initialRemoteJoin;
	}

	public static boolean canReleaseTerrain() {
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

	/** Advances singleplayer readiness early and releases multiplayer chunk gates once the chunk arrives. */
	public static void onTrackerTick(final LevelLoadTracker tracker) {
		if (!acceleratesLoading()) return;
		if (overlayTracker == null) overlayTracker = tracker;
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

	/** Invoked when vanilla's readiness gate opens early; holds singleplayer physics until the chunk arrives. */
	public static void onGateReleased() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;
		boolean chunkPresent = player != null && level != null && hasPlayerChunk(level, player);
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
		levelReadySeen = true;
		if (loadStartMs < 0L) return;

		clientReadyAtMs = ClientRuntime.millis();
		loadStartMs = -1L;
		LoadingWork.worldArriving();
		markTimeline("Player entered the world");
		completeJoinWhenReady();
	}

	private static void completeJoinWhenReady() {
		if (PlaceholderWorld.active() || !levelReadySeen) return;
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || client.player.level() != client.level) return;

		if (initialRemoteJoin) {
			if (!ClientReadiness.loaded(client.player)) return;
			initialRemoteJoin = false;
			remoteWorldJoined = true;
		} else {
			if (phase == JoinPhase.NONE && overlayTracker == null && clientReadyAtMs < 0L) return;
			if (!hasPlayerChunk(client.level, client.player)) return;
		}

		clearOverlay();
		loadStartMs = -1L;
		if (NoLoadingScreenConfig.get().enabled) {
			if (clientReadyAtMs >= 0L) {
				LOGGER.info(
					"World data became available {}ms after player entry.",
					ClientRuntime.millis() - clientReadyAtMs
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
	}

	public static Component vanillaLoadingMessage() {
		if (suppressedConfigScreen != null) return suppressedConfigScreen.getTitle();
		if (resourceScreen != null) return resourceScreen.getTitle();
		return Component.translatable("multiplayer.downloadingTerrain");
	}

	public static @Nullable LevelLoadTracker overlayTracker() {
		LevelLoadTracker tracker = overlayTracker;
		if (tracker == null) return null;
		NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
		if (!config.enabled || !config.loadingOverlay) return null;

		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null) {
			return PlaceholderWorld.active() ? tracker : null;
		}
		if (!PlaceholderWorld.active() && levelReadySeen && hasPlayerChunk(minecraft.level, minecraft.player)) {
			clearOverlay();
			return null;
		}
		return tracker;
	}

	public static boolean shouldDrawOverlay() {
		NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
		if (!config.enabled || !config.loadingOverlay) return false;
		return PlaceholderWorld.active() || overlayTracker() != null;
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
		CapeContinuity.restore(positionedPlayer, true);
		if (holdActive && player != null && player == heldPlayer) {
			holdPos = player.position();
		}
	}

	private static boolean shouldHold(final LocalPlayer player) {
		if (!holdActive) return false;
		ClientLevel level = Minecraft.getInstance().level;
		if (!NoLoadingScreenConfig.get().enabled || player != heldPlayer || level == null
			|| player.level() != level || player.isPassenger()) {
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
		if (!acceleratesLoading() || PlaceholderWorld.active()) return;
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null || client.level == null || player.level() != client.level) return;
		if (!ClientReadiness.loaded(player) || player.tickCount == 0) {
			PlaceholderVisuals.resetView(player);
		}
	}

	public static void beforePlayerTick(final LocalPlayer player) {
		if (!acceleratesLoading() || ClientReadiness.loaded(player)) return;
		player.avatarState().tick(player.position(), Vec3.ZERO);
		PlaceholderVisuals.followView(player, 0.0, 0.0);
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
		if (!NoLoadingScreenConfig.get().enabled) return;
		long now = ClientRuntime.millis();
		timelineStart = now;
		timelineLast = now;
		LOGGER.info("{}.", label);
	}

	public static void markTimeline(final String label) {
		if (!NoLoadingScreenConfig.get().enabled) return;
		if (timelineStart < 0L) {
			beginTimeline(label);
			return;
		}
		long now = ClientRuntime.millis();
		LOGGER.info("{} after {}ms.", label, now - timelineLast);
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
		return LevelAccess.hasChunk(level, chunkPos);
	}
}
