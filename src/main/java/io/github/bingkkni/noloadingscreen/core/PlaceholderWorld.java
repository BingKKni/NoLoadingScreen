package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.mixin.AvatarAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.ClientCommonPacketListenerImplAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.LocalPlayerAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PlayerAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.PlayerEnvironment;
import io.github.bingkkni.noloadingscreen.core.platform.SceneFactory;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Manages a temporary retained or synthetic scene while vanilla has no active world. */
public final class PlaceholderWorld {
	private static final int CHUNK_RADIUS = 2;
	private static final int SEA_LEVEL = 63;
	private static final int PLACEHOLDER_ENTITY_ID = 1;
	private static final int MAX_RENDER_FAILURES = 3;

	/** Camera movement beyond 1 cm invalidates viewpoint-cached occlusion results. */
	private static final double VIEW_MOVED_DISTANCE_SQR = 1.0E-4;

	private static volatile @Nullable ClientLevel level;
	private static @Nullable LocalPlayer player;
	private static @Nullable MultiPlayerGameMode gameMode;
	private static volatile boolean installed;
	private static boolean synthetic;
	private static boolean preloadedTerrain;
	private static boolean promotable;
	private static boolean preloadMovementAllowed;
	private static @Nullable String preloadDimensionId;
	private static int syntheticRadius = CHUNK_RADIUS;
	private static boolean building;
	private static boolean uninstalling;
	private static boolean rendererHandoff;
	private static Vec3 adoptedView = Vec3.ZERO;
	private static int bindDepth;
	private static int renderFailures;

	private static final PlaceholderMovement movement = new PlaceholderMovement();
	private static final PlaceholderDeltaTracker renderClock = new PlaceholderDeltaTracker();
	private static final PlaceholderControls controls = new PlaceholderControls();
	private static final PlaceholderInteraction interaction = new PlaceholderInteraction();
	private static double walkingSpeed;
	private static double flyingSpeed;
	private static double syntheticFloor;
	private static GameType localMode = GameType.SURVIVAL;

	private static @Nullable ClientLevel savedLevel;
	private static @Nullable LocalPlayer savedPlayer;
	private static @Nullable MultiPlayerGameMode savedGameMode;

	private PlaceholderWorld() {}

	public static GameType localMode() {
		return localMode;
	}

	private static void applyFlightPolicy(final LocalPlayer localPlayer) {
		var abilities = localPlayer.getAbilities();
		// Strictly inherit server-granted flight abilities; only vanilla spectator allows noclip.
		controls.restrictFlight(abilities.mayfly);
		if (abilities.mayfly && gameMode.isSpectator()) controls.setFlying(true);
		abilities.flying = controls.flying();
		localPlayer.noPhysics = !promotable && localMode == GameType.SPECTATOR;
	}

	public static void captureCape() {
		if (installed && player != null) {
			player.setPos(movement.x(1), movement.y(1), movement.z(1));
			CapeContinuity.capture(player);
		}
	}

	public static boolean syntheticActive() {
		return installed && synthetic;
	}

	public static boolean hasPreloadedTerrain() {
		return installed && synthetic && preloadedTerrain;
	}

	public static boolean isPromotable() {
		return installed && synthetic && promotable && level != null && player != null;
	}

	public static @Nullable ClientLevel currentLevel() {
		return installed ? level : null;
	}

	public static int syntheticViewRadius(final int original) {
		if (promotable) return original;
		return preloadedTerrain ? Math.min(original, syntheticRadius) : Math.min(original, CHUNK_RADIUS);
	}

	public static boolean active() {
		return installed;
	}

	public static boolean owns(final LocalPlayer candidate) {
		Minecraft minecraft = Minecraft.getInstance();
		return installed
			&& candidate != null
			&& candidate == player
			&& level != null
			&& minecraft.level == level
			&& minecraft.player == candidate;
	}

	/** Synthetic players lack a PlayerInfo entry; adopted and live players use vanilla lookup. */
	public static @Nullable PlayerSkin skinFor(final AbstractClientPlayer candidate) {
		return installed && synthetic && candidate == player ? LocalSkinPreloader.get(candidate.getUUID()) : null;
	}

	private static boolean allowed() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		return renderFailures < MAX_RENDER_FAILURES;
	}

	public static boolean isBuilding() {
		return building;
	}

	// --- Adopting ---

	public static boolean adopt(
		final ClientLevel oldLevel,
		final LocalPlayer oldPlayer,
		final @Nullable MultiPlayerGameMode oldGameMode
	) {
		return adopt(oldLevel, oldPlayer, oldGameMode, true);
	}

	public static boolean adopt(
		final ClientLevel oldLevel,
		final LocalPlayer oldPlayer,
		final @Nullable MultiPlayerGameMode oldGameMode,
		final boolean dismissScreen
	) {
		return adopt(oldLevel, oldPlayer, oldGameMode, dismissScreen, null);
	}

	static boolean adopt(
		final ClientLevel oldLevel,
		final LocalPlayer oldPlayer,
		final @Nullable MultiPlayerGameMode oldGameMode,
		final boolean dismissScreen,
		final @Nullable PlaceholderPermissions permissions
	) {
		if (installed) return true;
		if (!allowed()) return false;

		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null || oldPlayer.isDeadOrDying()) return false;

		PlaceholderPermissions inheritedPermissions = permissions != null
			? permissions
			: PlaceholderPermissions.capture(oldPlayer, oldGameMode);
		((RetainedLightQueue) oldLevel).nls$retireLightQueue();
		level = oldLevel;
		player = oldPlayer;
		gameMode = oldGameMode != null ? oldGameMode : new MultiPlayerGameMode(minecraft, oldPlayer.connection);
		synthetic = false;
		installed = true;

		try {
			adoptedView = SceneRenderer.cameraPosition(minecraft);
			((ClientCommonPacketListenerImplAccessor) oldPlayer.connection).nls$setConnection(new PlaceholderConnection());
			if (!bind()) throw new IllegalStateException("Cannot restore placeholder permissions");
			try {
				inheritedPermissions.apply(oldPlayer);
			} finally {
				unbind();
			}
			initializeMovement();
			restoreView(dismissScreen);
			NoLoadingScreen.LOGGER.info("Adopted the outgoing world for the placeholder (captured gameMode={})", oldGameMode != null);
		} catch (Throwable t) {
			NoLoadingScreen.LOGGER.warn("Could not adopt the outgoing world, falling back to vanilla", t);
			uninstall();
			return false;
		}
		return true;
	}

	// --- Synthesising ---

	public static boolean synthesise(
		final RegistryAccess.Frozen registries,
		final @Nullable FeatureFlagSet features,
		final @Nullable Holder<DimensionType> dimensionType,
		final @Nullable ResourceKey<Level> dimension,
		final Vec3 pos,
		final float yRot,
		final float xRot
	) {
		return synthesise(registries, features, dimensionType, dimension, pos, yRot, xRot, true);
	}

	public static boolean synthesise(
		final RegistryAccess.Frozen registries,
		final @Nullable FeatureFlagSet features,
		final @Nullable Holder<DimensionType> dimensionType,
		final @Nullable ResourceKey<Level> dimension,
		final Vec3 pos,
		final float yRot,
		final float xRot,
		final boolean dismissScreen
	) {
		return synthesiseInternal(
			registries, features, dimensionType, dimension, null, pos, yRot, xRot,
			dismissScreen, CHUNK_RADIUS, CHUNK_RADIUS, false, false, false, 0L, SEA_LEVEL,
			null, null, false, false, false, false, false
		);
	}

	public static boolean synthesisePromotable(
		final WorldPreloadPlatform.WorldStemSettings settings,
		final ResourceKey<Level> dimension,
		final String dimensionId,
		final Vec3 pos,
		final float yRot,
		final float xRot,
		final int chunkRadius,
		final int simDistance,
		final GameType gameType,
		final boolean mayFly,
		final boolean flying,
		final boolean movementAllowed,
		final WorldPreloadPlatform.@Nullable WorldEnvironment environment
	) {
		Minecraft.getInstance().options.setServerRenderDistance(0);
		return synthesiseInternal(
			settings.registries(),
			settings.features(),
			settings.dimensionType(),
			dimension,
			dimensionId,
			pos,
			yRot,
			xRot,
			true,
			chunkRadius,
			simDistance,
			settings.hardcore(),
			settings.isFlat(),
			settings.isDebug(),
			settings.biomeZoomSeed(),
			settings.seaLevel(),
			environment,
			gameType,
			mayFly,
			flying,
			movementAllowed,
			true,
			true
		);
	}

	private static boolean synthesiseInternal(
		final RegistryAccess.Frozen registries,
		final @Nullable FeatureFlagSet features,
		final @Nullable Holder<DimensionType> dimensionType,
		final @Nullable ResourceKey<Level> dimension,
		final @Nullable String dimensionId,
		final Vec3 pos,
		final float yRot,
		final float xRot,
		final boolean dismissScreen,
		final int chunkRadius,
		final int simDistance,
		final boolean hardcore,
		final boolean isFlat,
		final boolean isDebug,
		final long biomeZoomSeed,
		final int seaLevel,
		final WorldPreloadPlatform.@Nullable WorldEnvironment environment,
		final @Nullable GameType preloadedMode,
		final boolean mayFly,
		final boolean flying,
		final boolean movementAllowed,
		final boolean preload,
		final boolean isPromotable
	) {
		if (installed) return true;
		if (!allowed()) return false;

		Minecraft minecraft = Minecraft.getInstance();
		boolean activeProtocol = isPromotable
			? NoLoadingScreen.hasActivePlayProtocol(minecraft)
			: NoLoadingScreen.hasActiveConfigOrPlayProtocol(minecraft);
		if (minecraft.level != null || activeProtocol) return false;

		building = true;
		try {
			build(
				minecraft, registries, features, dimensionType, dimension, pos, yRot, xRot,
				chunkRadius, simDistance, hardcore, isFlat, isDebug, biomeZoomSeed, seaLevel,
				environment, flying
			);
		} catch (Throwable t) {
			NoLoadingScreen.LOGGER.warn("Could not build the placeholder world, keeping the vanilla loading screen", t);
			level = null;
			player = null;
			gameMode = null;
			return false;
		} finally {
			building = false;
		}

		synthetic = true;
		preloadedTerrain = preload;
		promotable = isPromotable;
		preloadMovementAllowed = isPromotable && movementAllowed;
		preloadDimensionId = isPromotable ? dimensionId : null;
		syntheticRadius = preload ? chunkRadius : CHUNK_RADIUS;
		installed = true;

		try {
			adoptedView = pos;
			initializeMovement(preloadedMode, mayFly, flying);
			minecraft.setCameraEntity(player);
			SceneRenderer.setLevel(minecraft, level);
			minecraft.particleEngine.setLevel(level);
			restoreView(dismissScreen);
		} catch (Throwable t) {
			NoLoadingScreen.LOGGER.warn("Could not install the placeholder world, falling back to vanilla", t);
			uninstall();
			return false;
		}
		return true;
	}

	private static void build(
		final Minecraft minecraft,
		final RegistryAccess.Frozen registries,
		final @Nullable FeatureFlagSet features,
		final @Nullable Holder<DimensionType> dimensionType,
		final @Nullable ResourceKey<Level> dimension,
		final Vec3 pos,
		final float yRot,
		final float xRot,
		final int chunkRadius,
		final int simDistance,
		final boolean hardcore,
		final boolean isFlat,
		final boolean isDebug,
		final long biomeZoomSeed,
		final int seaLevel,
		final WorldPreloadPlatform.@Nullable WorldEnvironment environment,
		final boolean flying
	) {
		FeatureFlagSet enabledFeatures = features != null ? features : FeatureFlags.DEFAULT_FLAGS;
		Holder<DimensionType> type = dimensionType != null
			? dimensionType
			: registries.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);

		PlaceholderConnection placeholderConnection = new PlaceholderConnection();
		SceneFactory.Scene scene = SceneFactory.createLevel(
			minecraft, placeholderConnection, registries, enabledFeatures, type, dimension,
			chunkRadius, simDistance, hardcore, isFlat, isDebug, biomeZoomSeed, seaLevel, environment
		);
		level = scene.level();
		level.getChunkSource().updateViewCenter(Mth.floor(pos.x) >> 4, Mth.floor(pos.z) >> 4);
		ClientPacketListener listener = scene.listener();
		placeholderConnection.retire(listener);
		gameMode = new MultiPlayerGameMode(minecraft, listener);

		LocalPlayer localPlayer = SceneFactory.createPlayer(gameMode, level);
		localPlayer.input = new KeyboardInput(minecraft.options);
		localPlayer.setId(PLACEHOLDER_ENTITY_ID);
		localPlayer.snapTo(pos.x, pos.y, pos.z, yRot, xRot);
		localPlayer.setOldPosAndRot();
		localPlayer.setOnGround(!flying);
		level.addEntity(localPlayer);
		player = localPlayer;
		syntheticFloor = pos.y;
	}

	/** Detaches the promotable ClientLevel without tearing down render engines or compiled chunk meshes. */
	public static @Nullable ClientLevel releaseForPromotion() {
		if (!isPromotable()) return null;
		ClientLevel detached = level;
		LocalPlayer fakePlayer = player;
		if (detached == null || fakePlayer == null) return null;

		captureCape();
		uninstalling = true;
		try (CleanupTasks cleanup = new CleanupTasks()) {
			try {
				Minecraft client = Minecraft.getInstance();
				cleanup.run(() -> client.options.keyAttack.setDown(false));
				cleanup.run(() -> client.options.keyUse.setDown(false));
				cleanup.run(PlaceholderWorld::discardQueuedClicks);
				cleanup.run(() -> {
					if (ScreenTransitions.isLocalScreen(ClientUi.screen(client))) {
						ClientUi.setScreen(client, null);
					}
				});
				cleanup.run(PlaceholderWorld::releaseAll);
				cleanup.run(() -> PlaceholderBlockEffects.clear(cleanup));
				cleanup.run(() -> PlaceholderItems.clear(cleanup));
				cleanup.run(PlaceholderEquipment::clear);
				cleanup.run(() -> detached.removeEntity(fakePlayer.getId(), Entity.RemovalReason.DISCARDED));
				cleanup.run(() -> detached.players().remove(fakePlayer));
			} finally {
				resetStateFields();
				level = null;
				player = null;
				gameMode = null;
				savedLevel = null;
				savedPlayer = null;
				savedGameMode = null;
				bindDepth = 0;
				renderClock.source = DeltaTracker.ZERO;
				interaction.reset();
			}
		} finally {
			uninstalling = false;
		}
		return detached;
	}

	// --- Lifecycle ---

	/** Restores camera attachment after teardown or repeated reconfiguration without re-meshing. */
	public static void restoreView(final boolean dismissScreen) {
		if (!installed || !bind()) return;
		try {
			Minecraft minecraft = Minecraft.getInstance();
			minecraft.gameRenderer.setLevel(level);
			minecraft.setCameraEntity(player);
			SceneRenderer.prepareView(minecraft);
			if (dismissScreen) dropScreen(minecraft);
			if (ClientDiagnostics.ENABLED && minecraft.options != null && minecraft.mouseHandler != null) {
				ClientDiagnostics.event("mouse.restore", "grabbed=" + minecraft.mouseHandler.isMouseGrabbed()
					+ " sensitivity=" + minecraft.options.sensitivity().get()
					+ " smooth=" + minecraft.options.smoothCamera
					+ " active=" + minecraft.isWindowActive()
					+ " screen=" + (ClientUi.screen(minecraft) == null ? "null" : ClientUi.screen(minecraft).getClass().getSimpleName()));
			}
		} finally {
			unbind();
		}
	}

	private static void dropScreen(final Minecraft minecraft) {
		if (bind()) {
			try {
				if (ClientUi.screen(minecraft) != null) {
					ClientUi.setScreen(minecraft, null);
				}
			} finally {
				unbind();
			}
		}
	}

	public static void releaseForRendererHandoff() {
		if (!installed) return;
		rendererHandoff = true;
		uninstall(false);
	}

	public static boolean rendererHandoffPending() {
		return rendererHandoff;
	}

	public static void finishRendererHandoff() {
		if (rendererHandoff) uninstall();
	}

	public static void rendererAttached() {
		rendererHandoff = false;
	}

	public static void uninstall() {
		uninstall(true);
	}

	private static void uninstall(final boolean detachRenderer) {
		if (uninstalling
			|| !rendererHandoff && !installed
				&& level == null
				&& player == null
				&& gameMode == null
				&& bindDepth == 0
				&& savedLevel == null
				&& savedPlayer == null
				&& savedGameMode == null) {
			return;
		}

		uninstalling = true;
		try (CleanupTasks cleanup = new CleanupTasks()) {
			try {
				Minecraft client = Minecraft.getInstance();
				cleanup.run(() -> client.options.keyAttack.setDown(false));
				cleanup.run(() -> client.options.keyUse.setDown(false));
				cleanup.run(PlaceholderWorld::discardQueuedClicks);
				cleanup.run(() -> {
					if (ScreenTransitions.isLocalScreen(ClientUi.screen(client))) {
						ClientUi.setScreen(client, null);
					}
				});
				cleanup.run(PlaceholderWorld::releaseAll);
				cleanup.run(() -> PlaceholderBlockEffects.clear(cleanup));
				cleanup.run(() -> PlaceholderItems.clear(cleanup));
				cleanup.run(PlaceholderEquipment::clear);
				installed = false;
				synthetic = false;
				boolean abandonedHandoff = detachRenderer && rendererHandoff;
				if (detachRenderer) rendererHandoff = false;
				if (detachRenderer && (client.level == null || abandonedHandoff)) {
					cleanup.run(() -> client.setCameraEntity(null));
					cleanup.run(() -> SceneRenderer.setLevel(client, null));
					cleanup.run(() -> client.particleEngine.setLevel(null));
					cleanup.run(() -> client.gameRenderer.setLevel(null));
				}
			} finally {
				resetStateFields();
				level = null;
				player = null;
				gameMode = null;
				savedLevel = null;
				savedPlayer = null;
				savedGameMode = null;
				bindDepth = 0;
				renderClock.source = DeltaTracker.ZERO;
				interaction.reset();
			}
		} finally {
			uninstalling = false;
		}
	}

	public static void onRenderFailed(final Throwable failure) {
		Minecraft minecraft = Minecraft.getInstance();
		NoLoadingScreen.LOGGER.error(
			"Placeholder world failed during rendering or local update; dropping it and falling back to vanilla "
				+ "(mode={}, bindDepth={}, phase={}, bound level/player/gameMode={}/{}/{}, placeholder level/player/gameMode={}/{}/{})",
			synthetic ? "synthesised" : "adopted",
			bindDepth,
			NoLoadingScreen.phase(),
			minecraft.level != null,
			minecraft.player != null,
			minecraft.gameMode != null,
			level != null,
			player != null,
			gameMode != null,
			failure
		);

		uninstall();

		if (++renderFailures >= MAX_RENDER_FAILURES) {
			NoLoadingScreen.LOGGER.error(
				"Placeholder world has failed {} times; leaving it off for the rest of this session.",
				renderFailures
			);
		}

		NoLoadingScreen.onPlaceholderFailed();
	}

	public static boolean bind() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		if (!installed) return false;

		ClientLevel placeholderLevel = level;
		LocalPlayer placeholderPlayer = player;
		MultiPlayerGameMode placeholderGameMode = gameMode;
		if (placeholderLevel == null || placeholderPlayer == null || placeholderGameMode == null) {
			NoLoadingScreen.LOGGER.error("Placeholder world is incomplete, dropping it");
			uninstall();
			return false;
		}

		Minecraft minecraft = Minecraft.getInstance();
		if (bindDepth == 0) {
			if (minecraft.level != null) return false;
			savedLevel = minecraft.level;
			savedPlayer = minecraft.player;
			savedGameMode = minecraft.gameMode;
		}

		minecraft.level = placeholderLevel;
		minecraft.player = placeholderPlayer;
		minecraft.gameMode = placeholderGameMode;
		bindDepth++;
		return true;
	}

	public static void unbind() {
		if (bindDepth == 0) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (--bindDepth > 0) {
			if (level != null && player != null && gameMode != null) {
				minecraft.level = level;
				minecraft.player = player;
				minecraft.gameMode = gameMode;
			}
			return;
		}

		if (level != null && minecraft.level == level) {
			minecraft.level = savedLevel;
			minecraft.player = savedPlayer;
			minecraft.gameMode = savedGameMode;
		}
		savedLevel = null;
		savedPlayer = null;
		savedGameMode = null;
	}

	public static void releaseAll() {
		if (bindDepth == 0) return;
		bindDepth = 1;
		unbind();
	}

	private static void resetStateFields() {
		installed = false;
		synthetic = false;
		preloadedTerrain = false;
		promotable = false;
		preloadMovementAllowed = false;
		preloadDimensionId = null;
		syntheticRadius = CHUNK_RADIUS;
	}

	private static void initializeMovement() {
		initializeMovement(null, false, false);
	}

	private static void initializeMovement(
		final @Nullable GameType preloadedMode,
		final boolean mayFly,
		final boolean flying
	) {
		if (!bind()) throw new IllegalStateException("Cannot initialize an unbound placeholder");
		try {
			if (preloadedMode != null) {
				gameMode.setLocalMode(preloadedMode);
				player.getAbilities().mayfly = mayFly;
				player.getAbilities().flying = mayFly && flying;
				player.setOnGround(!flying);
			}
			syncAppearance(player);
			resetMovement(player);
			if (promotable) {
				publishPreloadState(player);
			}
		} finally {
			unbind();
		}
	}

	private static void syncAppearance(final LocalPlayer localPlayer) {
		if (!synthetic) return;
		Options options = Minecraft.getInstance().options;
		int parts = 0;
		for (PlayerModelPart part : PlayerModelPart.values()) {
			if (options.isModelPartEnabled(part)) parts |= part.getMask();
		}
		localPlayer.getEntityData().set(AvatarAccessor.nls$modelCustomisation(), (byte) parts);
		localPlayer.setMainArm(options.mainHand().get());
	}

	private static void resetMovement(final LocalPlayer localPlayer) {
		interaction.reset();
		PlaceholderItems.clear();
		PlaceholderBlockEffects.clear();
		localMode = gameMode.getPlayerMode();
		PlaceholderEquipment.reset(localPlayer);
		Vec3 velocity = localPlayer.getDeltaMovement();
		movement.reset(
			localPlayer.xo,
			localPlayer.yo,
			localPlayer.zo,
			localPlayer.getX(),
			localPlayer.getY(),
			localPlayer.getZ(),
			velocity.x,
			velocity.y,
			velocity.z,
			localPlayer.onGround()
		);
		walkingSpeed = localPlayer.getAttributeValue(Attributes.MOVEMENT_SPEED);
		if (localPlayer.isSprinting()) walkingSpeed /= 1.3;
		flyingSpeed = localPlayer.getAbilities().getFlyingSpeed();
		Minecraft minecraft = Minecraft.getInstance();
		controls.reset(
			localPlayer.isSprinting(),
			localPlayer.getAbilities().flying,
			minecraft.options.keyUp.isDown(),
			minecraft.options.keyJump.isDown()
		);
		controls.setFlightToggleLocked(promotable);
		applyFlightPolicy(localPlayer);
		if (localPlayer.isFallFlying()) localPlayer.stopFallFlying();
		localPlayer.stopUsingItem();
		localPlayer.input = new KeyboardInput(minecraft.options);
		localPlayer.input.tick();
		updatePose(localPlayer);
		localPlayer.setOldPosAndRot();
	}

	public static void tick() {
		LocalPlayer localPlayer = player;
		ClientLevel placeholderLevel = level;
		if (!installed || localPlayer == null || placeholderLevel == null) return;

		if (!bind()) return;
		try {
			tickBound(localPlayer, placeholderLevel);
		} finally {
			unbind();
		}
	}

	private static void tickBound(final LocalPlayer localPlayer, final ClientLevel placeholderLevel) {
		Minecraft minecraft = Minecraft.getInstance();
		syncAppearance(localPlayer);
		boolean lookOnly = WorldPreload.isNewWorldPreview();
		boolean inputEnabled = !lookOnly && ClientUi.screen(minecraft) == null
			&& ClientUi.overlay(minecraft) == null
			&& minecraft.isWindowActive();
		boolean forwardDown = inputEnabled && minecraft.options.keyUp.isDown();
		boolean backwardDown = inputEnabled && minecraft.options.keyDown.isDown();
		boolean jumpDown = inputEnabled && minecraft.options.keyJump.isDown();
		boolean shiftDown = inputEnabled && minecraft.options.keyShift.isDown();
		boolean movementControlsEnabled = inputEnabled && (!promotable || preloadMovementAllowed);
		controls.tick(
			forwardDown,
			backwardDown,
			jumpDown,
			shiftDown,
			inputEnabled && minecraft.options.keySprint.isDown(),
			minecraft.options.sprintWindow().get(),
			movementControlsEnabled
		);
		applyFlightPolicy(localPlayer);
		boolean flying = controls.flying();
		localPlayer.setSprinting(controls.sprinting());
		PlaceholderEquipment.update(localPlayer);
		walkingSpeed = localPlayer.getAttributeValue(Attributes.MOVEMENT_SPEED) / (localPlayer.isSprinting() ? 1.3 : 1);
		localPlayer.input.tick();
		if (!inputEnabled) localPlayer.input.keyPresses = Input.EMPTY;
		localPlayer.setPos(movement.x(1), movement.y(1), movement.z(1));
		localPlayer.setOldPosAndRot();
		localPlayer.setOnGround(movement.onGround());
		updatePose(localPlayer);
		double sneakScale = localPlayer.isCrouching() ? localPlayer.getAttributeValue(Attributes.SNEAKING_SPEED) : 1.0;
		double friction = placeholderLevel.getBlockState(localPlayer.getBlockPosBelowThatAffectsMyMovement()).getBlock().getFriction();
		friction = modifiedFriction(friction, PlayerEnvironment.frictionModifier(localPlayer));
		double airDragModifier = PlayerEnvironment.airDragModifier(localPlayer);
		boolean inWater = localPlayer.isInWater() && !flying;
		double waterEfficiency = PlayerEnvironment.waterMovementEfficiency(localPlayer) * (localPlayer.onGround() ? 1.0 : 0.5);
		double waterSlowdown = localPlayer.isSprinting() ? 0.9 : ((LivingEntityAccessor) localPlayer).nls$waterSlowDown();
		waterSlowdown += (0.54600006 - waterSlowdown) * waterEfficiency;
		double waterAcceleration = 0.02 + (walkingSpeed - 0.02) * waterEfficiency;
		PlaceholderMovement.Physics physics = new PlaceholderMovement.Physics(
			walkingSpeed,
			flyingSpeed,
			((LivingEntityAccessor) localPlayer).nls$jumpPower(),
			localPlayer.getGravity(),
			friction,
			modifiedFriction(0.91, airDragModifier),
			modifiedFriction(0.98, airDragModifier),
			inWater,
			waterSlowdown,
			waterAcceleration
		);
		double forward = axis(forwardDown, backwardDown);
		double strafe = inputEnabled ? axis(minecraft.options.keyLeft.isDown(), minecraft.options.keyRight.isDown()) : 0.0;
		double inputScale = sneakScale / Math.max(1.0, Math.hypot(forward, strafe));
		boolean playerChunkLoaded = LevelAccess.hasChunk(
			placeholderLevel,
			Mth.floor(localPlayer.getX()) >> 4,
			Mth.floor(localPlayer.getZ()) >> 4
		);
		boolean movementEnabled = !lookOnly && (!promotable || (preloadMovementAllowed && playerChunkLoaded));
		movement.tick(
			forward * inputScale,
			strafe * inputScale,
			axis(jumpDown, shiftDown),
			localPlayer.getYRot(),
			physics,
			flying,
			controls.sprinting(),
			jumpDown,
			movementEnabled,
			synthetic && (!preloadedTerrain || !playerChunkLoaded)
				? syntheticFloor
				: placeholderLevel.getMinY(),
			placeholderLevel.getMaxY(),
			localPlayer.noPhysics,
			requested -> {
				Vec3 delta = new Vec3(requested.x(), requested.y(), requested.z());
				delta = ((PlayerAccessor) localPlayer).nls$backOffFromEdge(delta, MoverType.SELF);
				delta = ((EntityAccessor) localPlayer).nls$collide(delta);
				if (promotable) {
					delta = clampToMountedChunks(placeholderLevel, localPlayer, delta);
				}
				return new PlaceholderMovement.Motion(delta.x, delta.y, delta.z);
			}
		);
		if (movement.horizontalCollision() && !flying) controls.stopSprinting();
		localPlayer.setPos(movement.x(1), movement.y(1), movement.z(1));
		localPlayer.setOnGround(movement.onGround());
		Vec3 motion = new Vec3(
			movement.x(1) - movement.x(0),
			movement.y(1) - movement.y(0),
			movement.z(1) - movement.z(0)
		);
		localPlayer.setDeltaMovement(motion);
		updatePose(localPlayer);
		((LivingEntityAccessor) localPlayer).nls$updateSwimAmount();
		PlaceholderVisuals.tick(localPlayer, motion);
		tickArmRotation(localPlayer);
		if (promotable) {
			publishPreloadState(localPlayer);
		}
		SceneRenderer.tickCamera(minecraft);
		SceneRenderer.tickHands(minecraft, localPlayer);
		interaction.tick();
		PlaceholderItems.tick(localPlayer);
		PlaceholderBlockEffects.tick();
	}

	private static void tickArmRotation(final LocalPlayer localPlayer) {
		localPlayer.xBobO = localPlayer.xBob;
		localPlayer.yBobO = localPlayer.yBob;
		localPlayer.xBob += (localPlayer.getXRot() - localPlayer.xBob) * 0.5F;
		localPlayer.yBob += (localPlayer.getYRot() - localPlayer.yBob) * 0.5F;
	}

	private static double modifiedFriction(final double friction, final double modifier) {
		return Math.max(0.0, Math.min(1.0, 1.0 - (1.0 - friction) * modifier));
	}

	private static void updatePose(final LocalPlayer localPlayer) {
		PlayerEnvironment.sampleFluids(localPlayer);
		PlaceholderBlockEffects.updateUnderwater(localPlayer);
		localPlayer.updateSwimming();
		PlayerAccessor pose = (PlayerAccessor) localPlayer;
		((LocalPlayerAccessor) localPlayer).nls$setCrouching(
			!localPlayer.getAbilities().flying
				&& !localPlayer.isSwimming()
				&& !localPlayer.isPassenger()
				&& pose.nls$canFit(Pose.CROUCHING)
				&& (localPlayer.isShiftKeyDown() || !localPlayer.isSleeping() && !pose.nls$canFit(Pose.STANDING))
		);
		if (localPlayer.noPhysics) {
			localPlayer.setPose(Pose.STANDING);
		} else {
			pose.nls$updatePlayerPose();
		}
	}

	public static void refreshEnvironment() {
		Minecraft minecraft = Minecraft.getInstance();
		if (installed && level != null && minecraft.level == level) {
			SceneRenderer.refreshEnvironment(minecraft, level);
		}
	}

	public static DeltaTracker prepareRender(final DeltaTracker deltaTracker) {
		LocalPlayer localPlayer = player;
		if (!installed || localPlayer == null || Minecraft.getInstance().level != level) {
			return deltaTracker;
		}

		DeltaTracker localTime = LoadingWaitLoop.renderTime(deltaTracker);
		float partialTick = localTime.getGameTimeDeltaPartialTick(true);
		localPlayer.setPos(movement.x(partialTick), movement.y(partialTick), movement.z(partialTick));
		localPlayer.setOldPosAndRot();
		if (promotable) {
			publishPreloadState(localPlayer);
		}
		renderClock.source = localTime;
		return renderClock;
	}

	public static @Nullable PreloadMotionState capturePromotedMotionState() {
		if (!isPromotable() || player == null || preloadDimensionId == null) return null;
		return WorldPreloadPlatform.captureClientMotionState(
			player, preloadDimensionId, movement, controls, preloadMovementAllowed
		);
	}

	public static float @Nullable [] currentLook() {
		LocalPlayer localPlayer = player;
		if (!installed || localPlayer == null) return null;
		return new float[] {
			localPlayer.getYRot(), localPlayer.getXRot(),
			localPlayer.xBob, localPlayer.yBob, localPlayer.xBobO, localPlayer.yBobO
		};
	}

	public static void applyLook(final float @Nullable [] look) {
		LocalPlayer localPlayer = player;
		if (!installed || localPlayer == null || look == null || look.length < 6) return;
		WorldPreloadPlatform.applyClientLook(localPlayer, look[0], look[1], look[2], look[3], look[4], look[5]);
	}

	private static void publishPreloadState(final LocalPlayer localPlayer) {
		if (preloadDimensionId == null) return;
		WorldPreload.publishClientState(
			WorldPreloadPlatform.captureClientMotionState(
				localPlayer, preloadDimensionId, movement, controls, preloadMovementAllowed
			)
		);
	}

	private static Vec3 clampToMountedChunks(final ClientLevel targetLevel, final LocalPlayer localPlayer, final Vec3 delta) {
		var box = localPlayer.getBoundingBox();
		if (areChunksMounted(targetLevel, box.move(delta.x, delta.y, delta.z))) {
			return delta;
		}
		double dx = areChunksMounted(targetLevel, box.move(delta.x, delta.y, 0.0)) ? delta.x : 0.0;
		double dz = areChunksMounted(targetLevel, box.move(dx, delta.y, delta.z)) ? delta.z : 0.0;
		return new Vec3(dx, delta.y, dz);
	}

	private static boolean areChunksMounted(final ClientLevel targetLevel, final net.minecraft.world.phys.AABB box) {
		int minCX = Mth.floor(box.minX) >> 4;
		int maxCX = Mth.floor(box.maxX) >> 4;
		int minCZ = Mth.floor(box.minZ) >> 4;
		int maxCZ = Mth.floor(box.maxZ) >> 4;
		for (int cx = minCX; cx <= maxCX; cx++) {
			for (int cz = minCZ; cz <= maxCZ; cz++) {
				if (!LevelAccess.hasChunk(targetLevel, cx, cz)) return false;
			}
		}
		return true;
	}

	public static DeltaTracker renderDelta(final DeltaTracker deltaTracker) {
		return isBound() ? renderClock : deltaTracker;
	}

	public static boolean retainsForRendering(final Object candidate) {
		if (!isBound()) return false;
		return candidate instanceof Entity entity && entity.level() == level
			|| candidate instanceof BlockEntity block && block.getLevel() == level;
	}

	private static boolean isBound() {
		return installed && level != null && Minecraft.getInstance().level == level;
	}

	/** Returns true once the camera has moved away from the adopted viewpoint. */
	public static boolean viewMoved() {
		return SceneRenderer.cameraPosition(Minecraft.getInstance()).distanceToSqr(adoptedView) > VIEW_MOVED_DISTANCE_SQR;
	}

	public static float localPartialTick(final float original) {
		return isBound() ? renderClock.getGameTimeDeltaPartialTick(true) : original;
	}

	public static float entityPartialTick(final Entity entity, final float original) {
		return isBound()
			? (entity == player || PlaceholderItems.owns(entity) ? localPartialTick(original) : 1.0F)
			: original;
	}

	private static final class PlaceholderDeltaTracker implements DeltaTracker {
		private DeltaTracker source = DeltaTracker.ZERO;

		@Override
		public float getGameTimeDeltaTicks() {
			return 0.0F;
		}

		@Override
		public float getGameTimeDeltaPartialTick(final boolean ignoreFrozenGame) {
			return ignoreFrozenGame ? this.source.getGameTimeDeltaPartialTick(true) : 1.0F;
		}

		@Override
		public float getRealtimeDeltaTicks() {
			return this.source.getRealtimeDeltaTicks();
		}
	}

	private static float axis(final boolean positive, final boolean negative) {
		return (positive ? 1.0F : 0.0F) - (negative ? 1.0F : 0.0F);
	}

	public static void discardQueuedClicks() {
		for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
			while (mapping.consumeClick()) {
				// drain
			}
		}
	}

	private static boolean consumeClicks(final KeyMapping key) {
		boolean pressed = false;
		while (key.consumeClick()) pressed = true;
		return pressed;
	}

	public static void handleSafeKeybinds() {
		ClientDiagnostics.count("inputPolls");
		if (!installed) return;
		if (WorldPreload.isNewWorldPreview()) {
			discardQueuedClicks();
			return;
		}

		Minecraft minecraft = Minecraft.getInstance();
		while (minecraft.options.keyTogglePerspective.consumeClick()) {
			CameraType previous = minecraft.options.getCameraType();
			minecraft.options.setCameraType(previous.cycle());
			if (previous.isFirstPerson() != minecraft.options.getCameraType().isFirstPerson()) {
				minecraft.gameRenderer.checkEntityPostEffect(
					minecraft.options.getCameraType().isFirstPerson() ? minecraft.getCameraEntity() : null
				);
			}
		}

		if (minecraft.options.keyChat.consumeClick() && ClientUi.screen(minecraft) == null) {
			boolean bound = bind();
			try {
				if (bound) ClientUi.openChat(minecraft, ChatComponent.ChatMethod.MESSAGE);
			} finally {
				if (bound) unbind();
			}
		}

		if (minecraft.options.keyCommand.consumeClick() && ClientUi.screen(minecraft) == null) {
			boolean bound = bind();
			try {
				if (bound) ClientUi.openChat(minecraft, ChatComponent.ChatMethod.COMMAND);
			} finally {
				if (bound) unbind();
			}
		}

		if (!promotable && minecraft.options.keyInventory.consumeClick() && ClientUi.screen(minecraft) == null && bind()) {
			try {
				if (!player.isSpectator()) {
					ClientUi.setScreen(
						minecraft,
						player.isCreative()
							? new LoadingCreativeInventoryScreen(player)
							: new LoadingInventoryScreen(player)
					);
				}
			} finally {
				unbind();
			}
		}

		if (!promotable && ClientUi.screen(minecraft) == null && ClientUi.overlay(minecraft) == null && bind()) {
			try {
				for (int slot = 0; slot < 9; slot++) {
					while (minecraft.options.keyHotbarSlots[slot].consumeClick()) {
						PlaceholderInteraction.selectSlot(player, slot);
					}
				}
				while (minecraft.options.keySwapOffhand.consumeClick()) PlaceholderInteraction.swapOffhand(player);
				while (minecraft.options.keyDrop.consumeClick()) {
					PlaceholderItems.dropSelected(player, minecraft.hasControlDown());
				}
				boolean attack = consumeClicks(minecraft.options.keyAttack);
				boolean use = minecraft.options.keyUse.consumeClick();
				if (attack) PlaceholderInteraction.swing(player);
				if (use || minecraft.options.keyUse.isDown()) interaction.use(player);
				while (minecraft.options.keyPickItem.consumeClick()) PlaceholderInteraction.pickBlock(player);
			} catch (Throwable failure) {
				onRenderFailed(failure);
			} finally {
				unbind();
			}
		}
		discardQueuedClicks();
	}
}
