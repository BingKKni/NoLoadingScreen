package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.smoke.platform.ScreenshotTarget;
import io.github.bingkkni.noloadingscreen.verification.ReleaseArtifactVerification;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;

/** Shared real integrated-server creation, save ownership, and Preload Mode reopen acceptance. */
public final class WorldImmersiveGpuSmoke {
	private enum Stage {
		BOOT,
		OPTIONS_RENDER,
		CREATE,
		JOIN,
		SETTLE,
		SYNC,
		REOPEN_PRELOAD,
		VERIFY_PRELOAD,
		DONE
	}

	private static final boolean CREATE_PRELOAD = Boolean.getBoolean("nls.verify.createPreload");
	private static final String SCREENSHOTS_DIR = System.getProperty("nls.verify.screenshotsDir", "");
	private static final long SECOND_NS = 1_000_000_000L;
	private static Stage stage = Stage.BOOT;
	private static long startNs;
	private static long attachmentWaitStartNs;
	private static int optionFrames;
	private static int joinFrames;
	private static boolean capturedCreateLoading;
	private static boolean capturedCreatePreview;
	private static boolean sawCreationPreview;
	private static boolean capturedCreateEntered;
	private static boolean capturedReopenPreload;
	private static long reopenTerrainMountedNs;
	private static boolean capturedReopenEntered;
	private static long reopenEnteredNs;
	private static boolean requestedReopenSettled;
	private static final AtomicBoolean reopenSettledComplete = new AtomicBoolean();
	private static boolean nested;
	private static String folder;
	private static final AtomicBoolean markerApplied = new AtomicBoolean();
	static BlockPos anvilPos;
	static BlockPos grassPos;
	static BlockPos flowerPos;
	private static boolean sawPreloadSession;
	private static boolean sawPromotedSession;
	private static boolean appliedPreloadInput;
	private static boolean sawPreloadMove;
	private static boolean savedFlying;
	private static double savedX;
	private static double savedZ;
	private static float savedYRot;
	private static int preloadPulseTick;

	private WorldImmersiveGpuSmoke() {}

	public static void afterFrame(final Minecraft client) throws Exception {
		if (stage == Stage.VERIFY_PRELOAD) {
			observePreload(client);
		}
		if (nested || stage == Stage.DONE || !client.isGameLoadFinished() || ClientUi.overlay(client) != null) return;
		if (ClientUi.screen(client) instanceof DisconnectedScreen disconnected) {
			throw new AssertionError("Unexpected integrated-server disconnect during " + stage + ": " + disconnected.getNarrationMessage().getString());
		}
		long now = System.nanoTime();
		nested = true;
		try {
			switch (stage) {
				case BOOT -> {
					if (Runtime.version().feature() != Integer.getInteger("nls.verify.minimumJava", 21)) {
						throw new AssertionError("World GPU test must run on its minimum Java, got Java " + Runtime.version().feature());
					}
					if (startNs == 0L) {
						ReleaseArtifactVerification.run();
						startNs = now;
						return;
					}
					if (now - startNs < 1_000_000_000L) return;
					if (!(ClientUi.screen(client) instanceof TitleScreen)) {
						WorldStartupScreens.continueWarnings(client);
						if (now - startNs > 30_000_000_000L) throw new AssertionError("Startup screen did not reach title: " + ClientUi.screen(client));
						return;
					}
					if (client.level != null) throw new AssertionError("Smoke test must not start inside a world");
					if (!NoLoadingScreenConfig.get().preloadMode) {
						throw new AssertionError("Expected preloadMode to default ON");
					}
					NoLoadingScreenConfig.get().overlayEnterWorld = true;
					NoLoadingScreenConfig.get().joinServer = true;
					ClientUi.setScreen(client, new NoLoadingScreenOptionsScreen(ClientUi.screen(client)));
					optionFrames = 0;
					stage = Stage.OPTIONS_RENDER;
				}
				case OPTIONS_RENDER -> {
					if (!(ClientUi.screen(client) instanceof NoLoadingScreenOptionsScreen optionsScreen)) {
						throw new AssertionError("Expected NoLoadingScreenOptionsScreen to be mounted");
					}
					optionFrames++;
					if (optionFrames < 6) return;
					optionsScreen.onClose();
					if (!Files.isRegularFile(Path.of("config", "noloadingscreen.json"))) {
						throw new AssertionError("Closing NoLoadingScreenOptionsScreen did not persist config/noloadingscreen.json");
					}
					NoLoadingScreenConfig savedConfig = NoLoadingScreenConfig.loadFrom(Path.of("config", "noloadingscreen.json"));
					if (!savedConfig.overlayEnterWorld || !savedConfig.joinServer || !savedConfig.preloadMode) {
						throw new AssertionError("Settings values did not persist");
					}
					NoLoadingScreen.LOGGER.info("WorldPreloadGpuSmoke: NoLoadingScreenOptionsScreen rendered {} frames cleanly", Integer.valueOf(optionFrames));
					NoLoadingScreenConfig.get().enabled = true;
					NoLoadingScreenConfig.get().loadWorld = true;
					NoLoadingScreenConfig.get().saveWorld = true;
					NoLoadingScreenConfig.get().overlayEnterWorld = true;
					NoLoadingScreenConfig.get().preloadMode = CREATE_PRELOAD;
					stage = Stage.CREATE;
					CreateWorldScreen.openFresh(client, () -> {
						throw new AssertionError("World creation cancelled");
					});
				}
				case CREATE -> {
					if (!(ClientUi.screen(client) instanceof CreateWorldScreen screen)) return;
					screen.getUiState().setName("NLS isolated world " + System.currentTimeMillis());
					screen.getUiState().setSeed("314159265");
					screen.getUiState().setGenerateStructures(false);
					screen.getUiState().setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
					folder = screen.getUiState().getTargetFolder();
					stage = Stage.JOIN;
					var create = CreateWorldScreen.class.getDeclaredMethod("onCreate");
					create.setAccessible(true);
					create.invoke(screen);
				}
				case JOIN -> {
					captureCreateLoading(client);
					if (client.level == null || client.player == null || PlaceholderWorld.active()) return;
					startNs = now;
					stage = Stage.SETTLE;
				}
				case SETTLE -> {
					if (!SCREENSHOTS_DIR.isBlank() && !capturedCreateEntered) {
						capturedCreateEntered = capture(client, "02_create_entered.png", null);
					}
					if (now - startNs < 1_500_000_000L) return;
					var server = client.getSingleplayerServer();
					var id = client.player.getUUID();
					server.execute(() -> {
						var player = server.getPlayerList().getPlayer(id);
						ServerLevel serverLevel = (ServerLevel) player.level();
						BlockPos base = player.blockPosition();
						NativeFeedbackSmoke.prepareMovementFloor(serverLevel, base);
						serverLevel.setBlockAndUpdate(base.east(2).below(), Blocks.STONE.defaultBlockState());
						serverLevel.setBlockAndUpdate(base.east(3).below(), Blocks.GRASS_BLOCK.defaultBlockState());
						serverLevel.setBlockAndUpdate(base.east(4).below(), Blocks.GRASS_BLOCK.defaultBlockState());
						anvilPos = base.east(2);
						grassPos = base.east(3);
						flowerPos = base.east(4);
						serverLevel.setBlockAndUpdate(anvilPos, Blocks.ANVIL.defaultBlockState());
						serverLevel.setBlockAndUpdate(grassPos, Blocks.SHORT_GRASS.defaultBlockState());
						serverLevel.setBlockAndUpdate(flowerPos, Blocks.POPPY.defaultBlockState());
						ArmorStand marker = new ArmorStand(serverLevel, base.getX() + 2.5, base.getY(), base.getZ() + 2.5);
						marker.setNoGravity(true);
						marker.setCustomName(Component.literal("NlsPreloadMarker"));
						serverLevel.addFreshEntity(marker);
						player.getInventory().setSelectedSlot(0);
						player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
						player.getFoodData().setFoodLevel(10);
						player.getFoodData().setSaturation(0.0F);
						player.setHealth(13.0F);
						markerApplied.set(true);
					});
					stage = Stage.SYNC;
				}
				case SYNC -> {
					if (!markerApplied.get() || client.player.getHealth() != 13.0F || client.player.getInventory().getItem(0).getCount() != 7) {
						return;
					}
					savedX = client.player.getX();
					savedZ = client.player.getZ();
					savedYRot = client.player.getYRot();
					savedFlying = client.player.getAbilities().flying;
					WorldLifecycleProbe.expectSave();
					client.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
					client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")), false);
					ClientUi.setScreen(client, new TitleScreen());
					if (!Files.isRegularFile(Path.of("saves", folder, "level.dat"))) {
						throw new AssertionError("World was not saved to isolated saves directory");
					}
					WorldLifecycleProbe.verifySave();
					stage = Stage.REOPEN_PRELOAD;
				}
				case REOPEN_PRELOAD -> {
					WorldLifecycleProbe.beginPreload();
					NoLoadingScreenConfig.get().preloadMode = true;
					sawPreloadSession = false;
					sawPromotedSession = false;
					appliedPreloadInput = false;
					sawPreloadMove = false;
					preloadPulseTick = 0;
					stage = Stage.VERIFY_PRELOAD;
					attachmentWaitStartNs = 0L;
					client.createWorldOpenFlows().openWorld(folder, () -> {
						throw new AssertionError("Preload reopen cancelled");
					});
					observePreload(client);
				}
				case VERIFY_PRELOAD -> {
					if (!SCREENSHOTS_DIR.isBlank()) captureReopen(client, now);
					if (client.player == null || client.level == null || PlaceholderWorld.active()
						|| WorldPreload.active()
						|| !client.player.connection.hasClientLoaded() || client.player.tickCount < 25) {
						return;
					}
					releaseMovementKeys(client);
					if (!SCREENSHOTS_DIR.isBlank() && !reopenSettledComplete.get() && now - reopenEnteredNs < 2 * SECOND_NS) return;
					if (attachmentWaitStartNs == 0L) attachmentWaitStartNs = now;
					ItemStack inventory = client.player.getInventory().getItem(0);
					if (!inventory.is(Items.DIAMOND) || inventory.getCount() != 7 || client.player.getHealth() != 13.0F) {
						throw new AssertionError("Saved player mismatch: inventory=" + inventory + " health=" + client.player.getHealth());
					}
					if (!client.level.getBlockState(anvilPos).is(Blocks.ANVIL)) {
						throw new AssertionError("Saved Anvil missing after preload");
					}
					if (!client.level.getBlockState(grassPos).is(Blocks.SHORT_GRASS)) {
						throw new AssertionError("Saved ShortGrass missing after preload");
					}
					if (!client.level.getBlockState(flowerPos).is(Blocks.POPPY)) {
						throw new AssertionError("Saved Poppy missing after preload");
					}
					boolean sawNamedEntity = false;
					for (var entity : client.level.entitiesForRendering()) {
						if (entity.getCustomName() != null && "NlsPreloadMarker".equals(entity.getCustomName().getString())) {
							sawNamedEntity = true;
							break;
						}
					}
					if (!sawNamedEntity) {
						if (now - attachmentWaitStartNs < 10_000_000_000L) return;
						throw new AssertionError("Saved entity custom-name metadata absent ten seconds after preload completion");
					}
					if (!sawPreloadSession || !sawPromotedSession) {
						throw new AssertionError("Expected preload and promotion lifecycle: preloaded=" + sawPreloadSession + " promoted=" + sawPromotedSession);
					}
					float yawDelta = Math.abs(Mth.wrapDegrees(client.player.getYRot() - (savedYRot + 35.0F)));
					if (appliedPreloadInput && yawDelta > 10.0F) {
						throw new AssertionError("Preload look direction snapped back; expected near " + (savedYRot + 35.0F) + ", got " + client.player.getYRot());
					}
					if (sawPreloadMove) {
						double dist = Math.hypot(client.player.getX() - savedX, client.player.getZ() - savedZ);
						if (dist <= 0.01) {
							throw new AssertionError("Preloaded movement snapped back to saved spawn: dist=" + dist);
						}
					}
					WorldLifecycleProbe.verifyPreload();
					NoLoadingScreen.LOGGER.info("[world-gpu] saved entity observed {}ms after readiness (moved={}, yawDelta={})",
						(now - attachmentWaitStartNs) / 1_000_000L, sawPreloadMove, yawDelta);
					finish(client);
				}
				default -> throw new AssertionError(stage);
			}
		} finally {
			nested = false;
		}
	}

	public static void captureCreateLoading(final Minecraft client) {
		if (stage != Stage.JOIN || SCREENSHOTS_DIR.isBlank() || capturedCreatePreview) return;
		if (!sawCreationPreview && WorldPreload.isAwaitingNewWorld()) {
			sawCreationPreview = true;
			NoLoadingScreen.LOGGER.info("[world-gpu] new-world preview started");
		}
		if (hasMountedPlaceholderChunks()) {
			capturedCreatePreview = capture(client, "01_create_loading.png", null);
		} else if (!capturedCreateLoading && (client.level == null || client.player == null || PlaceholderWorld.active()) && ++joinFrames >= 15) {
			capturedCreateLoading = capture(client, "01_create_loading.png", null);
		}
	}

	private static boolean hasMountedPlaceholderChunks() {
		var level = PlaceholderWorld.currentLevel();
		return PlaceholderWorld.active() && PlaceholderWorld.hasPreloadedTerrain() && level != null
			&& level.getChunkSource().getLoadedChunksCount() > 0;
	}

	private static void captureReopen(final Minecraft client, final long now) {
		if (PlaceholderWorld.active()) {
			if (!capturedReopenPreload && hasMountedPlaceholderChunks()) {
				// Give the renderer time to compile the mounted chunks.
				if (reopenTerrainMountedNs == 0L) reopenTerrainMountedNs = now;
				if (now - reopenTerrainMountedNs >= 650_000_000L) {
					capturedReopenPreload = capture(client, "03_reopen_preload.png", null);
				}
			}
			return;
		}
		if (!sawPromotedSession || client.level == null || client.player == null || WorldPreload.active()) return;
		if (reopenEnteredNs == 0L) reopenEnteredNs = now;
		if (!capturedReopenEntered) capturedReopenEntered = capture(client, "04_reopen_entered.png", null);
		if (!requestedReopenSettled && now - reopenEnteredNs >= SECOND_NS) {
			requestedReopenSettled = capture(client, "05_reopen_settled.png", reopenSettledComplete);
		}
	}

	private static boolean capture(final Minecraft client, final String name, final AtomicBoolean complete) {
		try {
			var target = ScreenshotTarget.get(client);
			if (target == null || target.width <= 0 || target.height <= 0 || target.getColorTexture() == null) return false;
			if (name.contains("_reopen_")) {
				boolean bound = PlaceholderWorld.bind();
				try {
					logLighting(client, name);
				} finally {
					if (bound) PlaceholderWorld.unbind();
				}
			}
			Path path = Path.of(SCREENSHOTS_DIR).resolve(name);
			Screenshot.takeScreenshot(target, image -> {
				try (image) {
					Files.createDirectories(path.getParent());
					image.writeToFile(path);
					NoLoadingScreen.LOGGER.info("[world-gpu] screenshot saved: {}", path);
				} catch (Exception failure) {
					NoLoadingScreen.LOGGER.warn("[world-gpu] screenshot write failed for {}: {}", path, failure.toString());
				} finally {
					if (complete != null) complete.set(true);
				}
			});
			return true;
		} catch (RuntimeException failure) {
			NoLoadingScreen.LOGGER.warn("[world-gpu] screenshot capture failed for {}: {}", name, failure.toString());
			return false;
		}
	}

	private static void logLighting(final Minecraft client, final String stage) {
		if (SCREENSHOTS_DIR.isBlank() || client.level == null || client.player == null) return;
		BlockPos pos = client.player.blockPosition();
		int sky = client.level.getBrightness(LightLayer.SKY, pos);
		int block = client.level.getBrightness(LightLayer.BLOCK, pos);
		long gameTime = client.level.getGameTime();
		String overworldClock = invokeValue(client.level, "getOverworldClockTime");
		String skyFactor = "unavailable";
		try {
			Object renderer = client.gameRenderer;
			Method cameraMethod = findMethod(renderer.getClass(), "mainCamera", "getMainCamera");
			Object camera = cameraMethod.invoke(renderer);
			Object probe = camera.getClass().getMethod("attributeProbe").invoke(camera);
			Class<?> attributes = Class.forName("net.minecraft.world.attribute.EnvironmentAttributes");
			Field skyLightFactor = attributes.getField("SKY_LIGHT_FACTOR");
			Method getValue = findMethod(probe.getClass(), "getValue");
			skyFactor = String.valueOf(getValue.invoke(probe, skyLightFactor.get(null), Float.valueOf(1.0F)));
		} catch (ReflectiveOperationException ignored) {
		}
		String extracted = "unavailable";
		try {
			Object renderer = client.gameRenderer;
			Object gameState = renderer.getClass().getMethod("gameRenderState").invoke(renderer);
			Object lightmap = gameState.getClass().getField("lightmapRenderState").get(gameState);
			Class<?> state = lightmap.getClass();
			extracted = state.getField("needsUpdate").get(lightmap) + "/"
				+ state.getField("skyFactor").get(lightmap) + "/" + state.getField("skyLightColor").get(lightmap);
		} catch (ReflectiveOperationException ignored) {
		}
		NoLoadingScreen.LOGGER.info(
			"[world-gpu] lighting stage={} pos={} skyLight={} blockLight={} skyFactor={} skyDarken={} gameTime={} overworldClock={} extracted(update/factor/color)={}",
			stage, pos, sky, block, skyFactor, client.level.getSkyDarken(), gameTime, overworldClock, extracted
		);
	}

	private static Method findMethod(final Class<?> type, final String... names) throws NoSuchMethodException {
		for (String name : names) {
			for (Method method : type.getMethods()) {
				if (method.getName().equals(name)) return method;
			}
		}
		throw new NoSuchMethodException(String.join("/", names));
	}

	private static String invokeValue(final Object target, final String name) {
		try {
			return String.valueOf(target.getClass().getMethod(name).invoke(target));
		} catch (ReflectiveOperationException ignored) {
			return "unavailable";
		}
	}

	private static void observePreload(final Minecraft client) {
		if (WorldPreload.active() || PlaceholderWorld.hasPreloadedTerrain()) {
			sawPreloadSession = true;
		}
		if (WorldPreload.isPromotedSession()) {
			sawPromotedSession = true;
		}
		if (PlaceholderWorld.isPromotable() && PlaceholderWorld.bind()) {
			try {
				if (client.player != null) {
					client.player.setYRot(savedYRot + 35.0F);
					appliedPreloadInput = true;
					client.options.keyUp.setDown(true);
					client.options.keySprint.setDown(true);
					// Exercise double-tap Space toggle attempt; locked flight stance must prevent takeoff/drop.
					boolean pulseJump = (preloadPulseTick++ % 2) == 0;
					client.options.keyJump.setDown(pulseJump);
					if (client.player.getAbilities().flying != savedFlying) {
						throw new AssertionError("Flight stance changed during preload (expected " + savedFlying + ", got " + client.player.getAbilities().flying + ")");
					}
					if (Math.hypot(client.player.getX() - savedX, client.player.getZ() - savedZ) > 0.05) {
						sawPreloadMove = true;
					}
					WorldPreload.publishClientState(PlaceholderWorld.capturePromotedMotionState());
				}
			} finally {
				PlaceholderWorld.unbind();
			}
		}
	}

	private static void releaseMovementKeys(final Minecraft client) {
		client.options.keyUp.setDown(false);
		client.options.keySprint.setDown(false);
		client.options.keyJump.setDown(false);
	}

	private static void finish(final Minecraft client) {
		LoadingPauseSmoke.verifyComplete();
		NativeFeedbackSmoke.verify();
		stage = Stage.DONE;
		releaseMovementKeys(client);
		NoLoadingScreenConfig.get().preloadMode = false;
		WorldLifecycleProbe.expectSave();
		client.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
		client.disconnect(new TitleScreen(), false);
		WorldLifecycleProbe.verifySave();
		NoLoadingScreen.LOGGER.info("WorldPreloadGpuSmoke PASSED");
		client.stop();
	}
}
