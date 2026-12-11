package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.mixin.ClientPlayNetHandlerAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.ClientPlayerEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.LivingEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PlayerEntityAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.SceneFactory;
import io.github.bingkkni.noloadingscreen.core.platform.PlaceholderMining;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import javax.annotation.Nullable;
import net.minecraft.block.BlockState;
import net.minecraft.client.GameSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.AbstractClientPlayerEntity;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.multiplayer.PlayerController;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.settings.PointOfView;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MoverType;
import net.minecraft.entity.Pose;
import net.minecraft.entity.ai.attributes.Attribute;
import net.minecraft.entity.ai.attributes.Attributes;
import net.minecraft.entity.ai.attributes.ModifiableAttributeInstance;
import net.minecraft.entity.player.PlayerAbilities;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.MovementInputFromOptions;
import net.minecraft.util.RegistryKey;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.world.DimensionType;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeMod;

/** Manages a temporary retained or synthetic scene while vanilla has no active world (1.16.5). */
public final class PlaceholderWorld {
	private static final int CHUNK_RADIUS = 2;
	private static final int PLACEHOLDER_ENTITY_ID = 1;
	private static final int MAX_RENDER_FAILURES = 3;
	private static final int DEFAULT_SPRINT_WINDOW = 7;
	private static final double VIEW_MOVED_DISTANCE_SQR = 1.0E-4;

	@Nullable private static volatile ClientWorld level;
	@Nullable private static ClientPlayerEntity player;
	@Nullable private static PlayerController gameMode;
	private static volatile boolean installed;
	private static boolean synthetic;
	private static boolean preloadedTerrain;
	private static boolean promotable;
	private static boolean preloadMovementAllowed;
	@Nullable private static String preloadDimensionId;
	private static int syntheticRadius = CHUNK_RADIUS;
	private static boolean building;
	private static boolean uninstalling;
	private static Vector3d adoptedView = Vector3d.ZERO;
	private static int bindDepth;
	private static int renderFailures;

	private static final PlaceholderMovement movement = new PlaceholderMovement();
	private static final PlaceholderControls controls = new PlaceholderControls();
	private static double walkingSpeed;
	private static double flyingSpeed;
	private static double syntheticFloor;
	private static GameType localMode = GameType.SURVIVAL;

	@Nullable private static ClientWorld savedLevel;
	@Nullable private static ClientPlayerEntity savedPlayer;
	@Nullable private static PlayerController savedGameMode;

	private PlaceholderWorld() {}

	public static GameType localMode() {
		return localMode;
	}

	private static void applyFlightPolicy(final ClientPlayerEntity localPlayer) {
		PlayerAbilities abilities = localPlayer.abilities;
		// Strictly inherit server-granted flight abilities; only vanilla spectator allows noclip.
		controls.restrictFlight(abilities.mayfly);
		if (abilities.mayfly && gameMode != null && gameMode.getPlayerMode() == GameType.SPECTATOR) {
			controls.setFlying(true);
		}
		abilities.flying = controls.flying();
		localPlayer.noPhysics = !promotable && localMode == GameType.SPECTATOR;
	}

	public static void captureCape() {
		if (installed && player != null) {
			player.setPos(movement.x(1.0F), movement.y(1.0F), movement.z(1.0F));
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

	@Nullable
	public static ClientWorld currentLevel() {
		return installed ? level : null;
	}

	public static int syntheticViewRadius(final int original) {
		if (promotable) return original;
		return preloadedTerrain ? Math.min(original, syntheticRadius) : Math.min(original, CHUNK_RADIUS);
	}

	public static boolean active() {
		return installed;
	}

	public static boolean owns(@Nullable final ClientPlayerEntity candidate) {
		Minecraft minecraft = Minecraft.getInstance();
		return installed
			&& candidate != null
			&& candidate == player
			&& level != null
			&& minecraft.level == level
			&& minecraft.player == candidate;
	}

	@Nullable
	public static LocalSkinPreloader.SkinEntry skinFor(final AbstractClientPlayerEntity candidate) {
		return installed && synthetic && candidate == player
			? LocalSkinPreloader.get(candidate.getUUID())
			: null;
	}

	private static boolean allowed() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		return renderFailures < MAX_RENDER_FAILURES;
	}

	public static boolean isBuilding() {
		return building;
	}

	public static boolean adopt(
		final ClientWorld oldLevel,
		final ClientPlayerEntity oldPlayer,
		@Nullable final PlayerController oldGameMode,
		final boolean dismissScreen
	) {
		return adopt(oldLevel, oldPlayer, oldGameMode, dismissScreen, null);
	}

	static boolean adopt(
		final ClientWorld oldLevel,
		final ClientPlayerEntity oldPlayer,
		@Nullable final PlayerController oldGameMode,
		final boolean dismissScreen,
		@Nullable final PlaceholderPermissions permissions
	) {
		if (installed) return true;
		if (!allowed()) return false;

		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null || oldPlayer.isDeadOrDying()) return false;

		PlaceholderPermissions inheritedPermissions = permissions != null
			? permissions
			: PlaceholderPermissions.capture(oldPlayer, oldGameMode);
		if (oldLevel instanceof RetainedLightQueue) {
			((RetainedLightQueue) oldLevel).nls$retireLightQueue();
		}
		level = oldLevel;
		player = oldPlayer;
		gameMode = oldGameMode != null ? oldGameMode : new PlayerController(minecraft, oldPlayer.connection);
		synthetic = false;
		installed = true;

		try {
			adoptedView = SceneRenderer.cameraPosition(minecraft);
			((ClientPlayNetHandlerAccessor) oldPlayer.connection).nls$setConnection(new PlaceholderConnection());
			if (!bind()) throw new IllegalStateException("Cannot restore placeholder permissions");
			try {
				inheritedPermissions.apply(oldPlayer);
			} finally {
				unbind();
			}
			initializeMovement();
			restoreView(dismissScreen);
			NoLoadingScreen.LOGGER.info(
				"Adopted the outgoing world for the placeholder (captured gameMode={})",
				Boolean.valueOf(oldGameMode != null)
			);
		} catch (Throwable t) {
			NoLoadingScreen.LOGGER.warn("Could not adopt the outgoing world, falling back to vanilla", t);
			uninstall();
			return false;
		}
		return true;
	}

	public static boolean synthesise(
		final DynamicRegistries.Impl registries,
		@Nullable final DimensionType dimensionType,
		@Nullable final RegistryKey<World> dimension,
		final Vector3d pos,
		final float yRot,
		final float xRot,
		final boolean dismissScreen
	) {
		return synthesiseInternal(
			registries, dimensionType, dimension, null, pos, yRot, xRot,
			dismissScreen, CHUNK_RADIUS, false, false, false, 0L,
			null, null, false, false, false, false, false
		);
	}

	public static boolean synthesisePromotable(
		final WorldPreloadPlatform.WorldStemSettings settings,
		final RegistryKey<World> dimension,
		final String dimensionId,
		final Vector3d pos,
		final float yRot,
		final float xRot,
		final int chunkRadius,
		final GameType gameType,
		final boolean mayFly,
		final boolean flying,
		final boolean movementAllowed,
		@Nullable final WorldPreloadPlatform.WorldEnvironment environment
	) {
		return synthesiseInternal(
			settings.registries(),
			settings.dimensionType(),
			dimension,
			dimensionId,
			pos,
			yRot,
			xRot,
			true,
			chunkRadius,
			settings.hardcore(),
			settings.isFlat(),
			settings.isDebug(),
			settings.biomeZoomSeed(),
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
		final DynamicRegistries.Impl registries,
		@Nullable final DimensionType dimensionType,
		@Nullable final RegistryKey<World> dimension,
		@Nullable final String dimensionId,
		final Vector3d pos,
		final float yRot,
		final float xRot,
		final boolean dismissScreen,
		final int chunkRadius,
		final boolean hardcore,
		final boolean isFlat,
		final boolean isDebug,
		final long biomeZoomSeed,
		@Nullable final WorldPreloadPlatform.WorldEnvironment environment,
		@Nullable final GameType preloadedMode,
		final boolean mayFly,
		final boolean flying,
		final boolean movementAllowed,
		final boolean preload,
		final boolean isPromotable
	) {
		if (installed) return true;
		if (!allowed()) return false;

		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null || NoLoadingScreen.hasActivePlayProtocol(minecraft)) return false;

		building = true;
		try {
			build(
				minecraft, registries, dimensionType, dimension, pos, yRot, xRot,
				chunkRadius, hardcore, isFlat, isDebug, biomeZoomSeed, environment, flying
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
			SceneRenderer.prepareView(minecraft);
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
		final DynamicRegistries.Impl registries,
		@Nullable final DimensionType dimensionType,
		@Nullable final RegistryKey<World> dimension,
		final Vector3d pos,
		final float yRot,
		final float xRot,
		final int chunkRadius,
		final boolean hardcore,
		final boolean isFlat,
		final boolean isDebug,
		final long biomeZoomSeed,
		@Nullable final WorldPreloadPlatform.WorldEnvironment environment,
		final boolean flying
	) {
		PlaceholderConnection placeholderConnection = new PlaceholderConnection();
		SceneFactory.Scene scene = SceneFactory.createLevel(
			minecraft, placeholderConnection, registries, dimensionType, dimension,
			chunkRadius, hardcore, isFlat, isDebug, biomeZoomSeed, environment
		);
		level = scene.level();
		ClientPlayNetHandler listener = scene.listener();
		gameMode = new PlayerController(minecraft, listener);

		ClientPlayerEntity localPlayer = SceneFactory.createPlayer(gameMode, level);
		localPlayer.input = new MovementInputFromOptions(minecraft.options);
		localPlayer.setId(PLACEHOLDER_ENTITY_ID);
		localPlayer.absMoveTo(pos.x, pos.y, pos.z, yRot, xRot);
		level.getChunkSource().updateViewCenter(MathHelper.floor(pos.x) >> 4, MathHelper.floor(pos.z) >> 4);
		syncOldPos(localPlayer);
		level.addPlayer(PLACEHOLDER_ENTITY_ID, localPlayer);
		player = localPlayer;
		syntheticFloor = pos.y;
		localPlayer.setOnGround(!flying);
	}

	@Nullable
	public static ClientWorld releaseForPromotion() {
		if (!isPromotable()) return null;
		ClientWorld detached = level;
		if (detached == null) return null;
		uninstalling = true;
		try (CleanupTasks cleanup = new CleanupTasks()) {
			final Minecraft client = Minecraft.getInstance();
			cleanup.run(new Runnable() {
				@Override
				public void run() {
					client.options.keyAttack.setDown(false);
				}
			});
			cleanup.run(new Runnable() {
				@Override
				public void run() {
					client.options.keyUse.setDown(false);
				}
			});
			cleanup.run(new Runnable() {
				@Override
				public void run() {
					discardQueuedClicks();
				}
			});
			cleanup.run(new Runnable() {
				@Override
				public void run() {
					if (ScreenTransitions.isLocalScreen(ClientUi.screen(client))) {
						ClientUi.setScreen(client, null);
					}
				}
			});
			cleanup.run(new Runnable() {
				@Override
				public void run() {
					releaseAll();
				}
			});
		} finally {
			try {
				if (player != null) {
					detached.removeEntity(player.getId());
				}
				Minecraft client = Minecraft.getInstance();
				if (client.level == null) {
					client.setCameraEntity(null);
					client.particleEngine.setLevel(null);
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
				uninstalling = false;
			}
		}
		return detached;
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

	public static void restoreView(final boolean dismissScreen) {
		if (!installed || !bind()) return;
		try {
			Minecraft minecraft = Minecraft.getInstance();
			SceneRenderer.prepareView(minecraft);
			minecraft.setCameraEntity(player);
			if (dismissScreen) {
				if (ClientUi.screen(minecraft) != null) ClientUi.setScreen(minecraft, null);
				if (ClientUi.screen(minecraft) == null && ClientUi.overlay(minecraft) == null) {
					minecraft.mouseHandler.grabMouse();
				}
			}
		} finally {
			unbind();
		}
	}

	public static void uninstall() {
		if (uninstalling
			|| !installed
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
				final Minecraft client = Minecraft.getInstance();
				cleanup.run(() -> {
					if (SavingWorldView.saving() && bind()) {
						try {
							PlaceholderMining.stop(client);
						} finally {
							unbind();
						}
					}
				});
				cleanup.run(new Runnable() {
					@Override
					public void run() {
						client.options.keyAttack.setDown(false);
					}
				});
				cleanup.run(new Runnable() {
					@Override
					public void run() {
						client.options.keyUse.setDown(false);
					}
				});
				cleanup.run(new Runnable() {
					@Override
					public void run() {
						discardQueuedClicks();
					}
				});
				cleanup.run(new Runnable() {
					@Override
					public void run() {
						if (ScreenTransitions.isLocalScreen(ClientUi.screen(client))) {
							ClientUi.setScreen(client, null);
						}
					}
				});
				cleanup.run(new Runnable() {
					@Override
					public void run() {
						releaseAll();
					}
				});
				installed = false;
				synthetic = false;
				cleanup.run(new Runnable() {
					@Override
					public void run() {
						if (client.level == null) client.setCameraEntity(null);
					}
				});
				cleanup.run(new Runnable() {
					@Override
					public void run() {
						if (client.level == null) SceneRenderer.setLevel(client, null);
					}
				});
				cleanup.run(new Runnable() {
					@Override
					public void run() {
						if (client.level == null) client.particleEngine.setLevel(null);
					}
				});
			} finally {
				resetStateFields();
				level = null;
				player = null;
				gameMode = null;
				savedLevel = null;
				savedPlayer = null;
				savedGameMode = null;
				bindDepth = 0;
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
			Integer.valueOf(bindDepth),
			NoLoadingScreen.phase(),
			Boolean.valueOf(minecraft.level != null),
			Boolean.valueOf(minecraft.player != null),
			Boolean.valueOf(minecraft.gameMode != null),
			Boolean.valueOf(level != null),
			Boolean.valueOf(player != null),
			Boolean.valueOf(gameMode != null),
			failure
		);

		uninstall();

		if (++renderFailures >= MAX_RENDER_FAILURES) {
			NoLoadingScreen.LOGGER.error(
				"Placeholder world has failed {} times; leaving it off for the rest of this session.",
				Integer.valueOf(renderFailures)
			);
		}

		NoLoadingScreen.onPlaceholderFailed();
	}

	public static boolean bind() {
		if (ReplayCompatibility.isReplayPlaybackActive()) return false;
		if (!installed) return false;

		ClientWorld placeholderLevel = level;
		ClientPlayerEntity placeholderPlayer = player;
		PlayerController placeholderGameMode = gameMode;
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

	private static void initializeMovement() {
		initializeMovement(null, false, false);
	}

	private static void initializeMovement(
		@Nullable final GameType preloadedMode,
		final boolean mayFly,
		final boolean flying
	) {
		if (!bind()) throw new IllegalStateException("Cannot initialize an unbound placeholder");
		try {
			if (preloadedMode != null && gameMode != null && player != null) {
				gameMode.setLocalMode(preloadedMode);
				player.abilities.mayfly = mayFly;
				player.abilities.flying = mayFly && flying;
				player.setOnGround(!flying);
			}
			syncAppearance(player);
			resetMovement(player);
			if (promotable && player != null) {
				publishPreloadState(player);
			}
		} finally {
			unbind();
		}
	}

	private static void syncAppearance(final ClientPlayerEntity localPlayer) {
		if (!synthetic) return;
		GameSettings options = Minecraft.getInstance().options;
		int parts = 0;
		for (PlayerModelPart part : PlayerModelPart.values()) {
			if (options.getModelParts().contains(part)) {
				parts |= part.getMask();
			}
		}
		localPlayer.getEntityData().set(PlayerEntityAccessor.nls$modelCustomisation(), Byte.valueOf((byte) parts));
		localPlayer.setMainArm(options.mainHand);
	}

	private static void resetMovement(final ClientPlayerEntity localPlayer) {
		localMode = gameMode != null ? gameMode.getPlayerMode() : GameType.SURVIVAL;
		Vector3d velocity = localPlayer.getDeltaMovement();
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
			localPlayer.isOnGround()
		);
		walkingSpeed = localPlayer.getAttributeValue(Attributes.MOVEMENT_SPEED);
		if (localPlayer.isSprinting()) walkingSpeed /= 1.3;
		flyingSpeed = localPlayer.abilities.getFlyingSpeed();
		Minecraft minecraft = Minecraft.getInstance();
		controls.reset(
			localPlayer.isSprinting(),
			localPlayer.abilities.flying,
			minecraft.options.keyUp.isDown(),
			minecraft.options.keyJump.isDown()
		);
		controls.setFlightToggleLocked(promotable);
		applyFlightPolicy(localPlayer);
		if (localPlayer.isFallFlying()) localPlayer.stopFallFlying();
		localPlayer.stopUsingItem();
		localPlayer.input = new MovementInputFromOptions(minecraft.options);
		localPlayer.input.tick(localPlayer.isMovingSlowly());
		updatePose(localPlayer);
		syncOldPos(localPlayer);
	}

	public static void tick() {
		ClientPlayerEntity localPlayer = player;
		ClientWorld placeholderLevel = level;
		if (!installed || localPlayer == null || placeholderLevel == null) return;

		if (!bind()) return;
		try {
			tickBound(localPlayer, placeholderLevel);
		} finally {
			unbind();
		}
	}

	private static void tickBound(final ClientPlayerEntity localPlayer, final ClientWorld placeholderLevel) {
		Minecraft minecraft = Minecraft.getInstance();
		PlaceholderMining.tick(minecraft);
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
			DEFAULT_SPRINT_WINDOW,
			movementControlsEnabled
		);
		applyFlightPolicy(localPlayer);
		boolean flying = controls.flying();
		localPlayer.setSprinting(controls.sprinting());
		walkingSpeed = localPlayer.getAttributeValue(Attributes.MOVEMENT_SPEED) / (localPlayer.isSprinting() ? 1.3 : 1.0);
		localPlayer.input.tick(localPlayer.isMovingSlowly());
		if (!inputEnabled) {
			localPlayer.input.forwardImpulse = 0.0F;
			localPlayer.input.leftImpulse = 0.0F;
			localPlayer.input.jumping = false;
			localPlayer.input.shiftKeyDown = false;
		}
		localPlayer.setPos(movement.x(1.0F), movement.y(1.0F), movement.z(1.0F));
		syncOldPos(localPlayer);
		localPlayer.setOnGround(movement.onGround());
		updatePose(localPlayer);
		double sneakScale = localPlayer.isCrouching() ? 0.3 : 1.0;
		BlockPos supportPos = ((EntityAccessor) localPlayer).nls$blockPosBelowThatAffectsMyMovement();
		BlockState supportState = placeholderLevel.getBlockState(supportPos);
		double friction = supportState.getSlipperiness(placeholderLevel, supportPos, localPlayer);
		boolean inWater = localPlayer.isInWater() && !flying;
		double depthStrider = Math.min(3.0, EnchantmentHelper.getDepthStrider(localPlayer)) / 3.0;
		double waterEfficiency = depthStrider * (localPlayer.isOnGround() ? 1.0 : 0.5);
		double waterSlowdown = localPlayer.isSprinting()
			? 0.9
			: ((LivingEntityAccessor) localPlayer).nls$waterSlowDown();
		waterSlowdown += (0.54600006 - waterSlowdown) * waterEfficiency;
		double waterAcceleration = 0.02 + (walkingSpeed - 0.02) * waterEfficiency;
		double gravity = sampleGravity(localPlayer);
		PlaceholderMovement.Physics physics = new PlaceholderMovement.Physics(
			walkingSpeed,
			flyingSpeed,
			((LivingEntityAccessor) localPlayer).nls$jumpPower(),
			gravity,
			friction,
			0.91,
			0.98,
			inWater,
			waterSlowdown,
			waterAcceleration
		);
		double forward = axis(forwardDown, backwardDown);
		double strafe = inputEnabled ? axis(minecraft.options.keyLeft.isDown(), minecraft.options.keyRight.isDown()) : 0.0;
		double inputScale = sneakScale / Math.max(1.0, Math.hypot(forward, strafe));
		final boolean playerChunkLoaded = LevelAccess.hasChunk(
			placeholderLevel,
			MathHelper.floor(localPlayer.getX()) >> 4,
			MathHelper.floor(localPlayer.getZ()) >> 4
		);
		boolean movementEnabled = !lookOnly && (!promotable || (preloadMovementAllowed && playerChunkLoaded));
		movement.tick(
			forward * inputScale,
			strafe * inputScale,
			axis(jumpDown, shiftDown),
			localPlayer.yRot,
			physics,
			flying,
			controls.sprinting(),
			jumpDown,
			movementEnabled,
			synthetic && (!preloadedTerrain || !playerChunkLoaded)
				? syntheticFloor
				: 0.0,
			placeholderLevel.getMaxBuildHeight(),
			localPlayer.noPhysics,
			new PlaceholderMovement.Collision() {
				@Override
				public PlaceholderMovement.Motion resolve(final PlaceholderMovement.Motion requested) {
					Vector3d delta = new Vector3d(requested.x(), requested.y(), requested.z());
					delta = ((PlayerEntityAccessor) localPlayer).nls$backOffFromEdge(delta, MoverType.SELF);
					delta = ((EntityAccessor) localPlayer).nls$collide(delta);
					if (promotable) {
						delta = clampToMountedChunks(placeholderLevel, localPlayer, delta);
					}
					return new PlaceholderMovement.Motion(delta.x, delta.y, delta.z);
				}
			}
		);
		if (movement.horizontalCollision() && !flying) controls.stopSprinting();
		localPlayer.setPos(movement.x(1.0F), movement.y(1.0F), movement.z(1.0F));
		localPlayer.setOnGround(movement.onGround());
		Vector3d motion = new Vector3d(
			movement.x(1.0F) - movement.x(0.0F),
			movement.y(1.0F) - movement.y(0.0F),
			movement.z(1.0F) - movement.z(0.0F)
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
		SceneRenderer.tickHands(minecraft);
	}

	private static double sampleGravity(final ClientPlayerEntity localPlayer) {
		try {
			Attribute gravityAttr = ForgeMod.ENTITY_GRAVITY.get();
			ModifiableAttributeInstance inst = gravityAttr != null ? localPlayer.getAttribute(gravityAttr) : null;
			if (inst != null) return inst.getValue();
		} catch (Throwable ignored) {
			// Fallback to vanilla default gravity when ForgeMod registry isn't bound yet.
		}
		return 0.08;
	}

	private static void syncOldPos(final ClientPlayerEntity localPlayer) {
		localPlayer.xo = localPlayer.xOld = localPlayer.getX();
		localPlayer.yo = localPlayer.yOld = localPlayer.getY();
		localPlayer.zo = localPlayer.zOld = localPlayer.getZ();
		localPlayer.yRotO = localPlayer.yRot;
		localPlayer.xRotO = localPlayer.xRot;
	}

	private static void tickArmRotation(final ClientPlayerEntity localPlayer) {
		localPlayer.xBobO = localPlayer.xBob;
		localPlayer.yBobO = localPlayer.yBob;
		localPlayer.xBob += (localPlayer.xRot - localPlayer.xBob) * 0.5F;
		localPlayer.yBob += (localPlayer.yRot - localPlayer.yBob) * 0.5F;
	}

	private static void updatePose(final ClientPlayerEntity localPlayer) {
		((EntityAccessor) localPlayer).nls$updateInWaterState();
		((PlayerEntityAccessor) localPlayer).nls$updateIsUnderwater();
		localPlayer.updateSwimming();
		boolean crouching = !localPlayer.abilities.flying
			&& !localPlayer.isSwimming()
			&& !localPlayer.isPassenger()
			&& (localPlayer.isShiftKeyDown() || !localPlayer.isSleeping() && !canFitStanding(localPlayer));
		((ClientPlayerEntityAccessor) localPlayer).nls$setCrouching(crouching);
		if (localPlayer.noPhysics) {
			localPlayer.setPose(Pose.STANDING);
		} else {
			((PlayerEntityAccessor) localPlayer).nls$updatePlayerPose();
		}
	}

	private static boolean canFitStanding(final ClientPlayerEntity localPlayer) {
		return localPlayer.level.noCollision(localPlayer, localPlayer.getLocalBoundsForPose(Pose.STANDING));
	}

	public static float prepareRender(final float partialTick) {
		ClientPlayerEntity localPlayer = player;
		if (!installed || localPlayer == null || Minecraft.getInstance().level != level) {
			return partialTick;
		}
		float localTick = LoadingWaitLoop.partialTick(partialTick);
		localPlayer.setPos(movement.x(localTick), movement.y(localTick), movement.z(localTick));
		syncOldPos(localPlayer);
		if (promotable) {
			publishPreloadState(localPlayer);
		}
		return localTick;
	}

	@Nullable
	public static PreloadMotionState capturePromotedMotionState() {
		if (!isPromotable() || player == null || preloadDimensionId == null) return null;
		return WorldPreloadPlatform.captureClientMotionState(
			player, preloadDimensionId, movement, controls, preloadMovementAllowed
		);
	}

	@Nullable
	public static float[] currentLook() {
		ClientPlayerEntity localPlayer = player;
		if (!installed || localPlayer == null) return null;
		return new float[] {
			localPlayer.yRot, localPlayer.xRot,
			localPlayer.xBob, localPlayer.yBob, localPlayer.xBobO, localPlayer.yBobO
		};
	}

	public static void applyLook(@Nullable final float[] look) {
		ClientPlayerEntity localPlayer = player;
		if (!installed || localPlayer == null || look == null || look.length < 6) return;
		WorldPreloadPlatform.applyClientLook(localPlayer, look[0], look[1], look[2], look[3], look[4], look[5]);
	}

	private static void publishPreloadState(final ClientPlayerEntity localPlayer) {
		if (preloadDimensionId == null) return;
		WorldPreload.publishClientState(
			WorldPreloadPlatform.captureClientMotionState(
				localPlayer, preloadDimensionId, movement, controls, preloadMovementAllowed
			)
		);
	}

	private static Vector3d clampToMountedChunks(
		final ClientWorld targetLevel,
		final ClientPlayerEntity localPlayer,
		final Vector3d delta
	) {
		AxisAlignedBB box = localPlayer.getBoundingBox();
		if (areChunksMounted(targetLevel, box.move(delta.x, delta.y, delta.z))) {
			return delta;
		}
		double dx = areChunksMounted(targetLevel, box.move(delta.x, delta.y, 0.0)) ? delta.x : 0.0;
		double dz = areChunksMounted(targetLevel, box.move(dx, delta.y, delta.z)) ? delta.z : 0.0;
		return new Vector3d(dx, delta.y, dz);
	}

	private static boolean areChunksMounted(final ClientWorld targetLevel, final AxisAlignedBB box) {
		int minCX = MathHelper.floor(box.minX) >> 4;
		int maxCX = MathHelper.floor(box.maxX) >> 4;
		int minCZ = MathHelper.floor(box.minZ) >> 4;
		int maxCZ = MathHelper.floor(box.maxZ) >> 4;
		for (int cx = minCX; cx <= maxCX; cx++) {
			for (int cz = minCZ; cz <= maxCZ; cz++) {
				if (!LevelAccess.hasChunk(targetLevel, cx, cz)) return false;
			}
		}
		return true;
	}

	public static boolean retainsForRendering(@Nullable final Object candidate) {
		if (!isBound() || candidate == null) return false;
		if (candidate instanceof Entity) {
			return ((Entity) candidate).level == level;
		}
		if (candidate instanceof TileEntity) {
			return ((TileEntity) candidate).getLevel() == level;
		}
		return false;
	}

	public static boolean isBound() {
		return installed && level != null && Minecraft.getInstance().level == level;
	}

	public static boolean viewMoved() {
		return SceneRenderer.cameraPosition(Minecraft.getInstance()).distanceToSqr(adoptedView) > VIEW_MOVED_DISTANCE_SQR;
	}

	public static float entityPartialTick(final Entity entity, final float original) {
		return isBound() ? (entity == player ? LoadingWaitLoop.partialTick(original) : 1.0F) : original;
	}

	private static float axis(final boolean positive, final boolean negative) {
		return (positive ? 1.0F : 0.0F) - (negative ? 1.0F : 0.0F);
	}

	public static void discardQueuedClicks() {
		for (KeyBinding mapping : Minecraft.getInstance().options.keyMappings) {
			while (mapping.consumeClick()) {
				// drain
			}
		}
	}

	public static void handleSafeKeybinds() {
		if (!installed) return;
		if (WorldPreload.isNewWorldPreview()) {
			discardQueuedClicks();
			return;
		}

		Minecraft minecraft = Minecraft.getInstance();
		while (minecraft.options.keyTogglePerspective.consumeClick()) {
			PointOfView previous = minecraft.options.getCameraType();
			minecraft.options.setCameraType(previous.cycle());
			if (previous.isFirstPerson() != minecraft.options.getCameraType().isFirstPerson()) {
				minecraft.gameRenderer.checkEntityPostEffect(
					minecraft.options.getCameraType().isFirstPerson() ? minecraft.getCameraEntity() : null
				);
			}
			minecraft.levelRenderer.needsUpdate();
		}

		if (minecraft.options.keyChat.consumeClick() && ClientUi.screen(minecraft) == null) {
			boolean bound = bind();
			try {
				if (bound) ClientUi.openChat(minecraft, "");
			} finally {
				if (bound) unbind();
			}
		}

		if (minecraft.options.keyCommand.consumeClick() && ClientUi.screen(minecraft) == null) {
			boolean bound = bind();
			try {
				if (bound) ClientUi.openChat(minecraft, "/");
			} finally {
				if (bound) unbind();
			}
		}

		if (!promotable && minecraft.options.keyInventory.consumeClick() && ClientUi.screen(minecraft) == null && bind()) {
			try {
				if (player != null && !player.isSpectator()) {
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
				if (player != null && !player.isSpectator()) {
					for (int slot = 0; slot < 9; slot++) {
						while (minecraft.options.keyHotbarSlots[slot].consumeClick()) {
							if (PlayerInventory.isHotbarSlot(slot)) {
								player.inventory.selected = slot;
							}
						}
					}
					while (minecraft.options.keySwapOffhand.consumeClick()) {
						int selected = player.inventory.selected;
						ItemStack main = player.inventory.getItem(selected);
						player.inventory.setItem(selected, player.inventory.offhand.get(0));
						player.inventory.offhand.set(0, main);
					}
					while (minecraft.options.keyAttack.consumeClick()) {
						PlaceholderMining.attack(minecraft);
						player.swing(Hand.MAIN_HAND);
					}
				}
			} finally {
				unbind();
			}
		}
	}
}
