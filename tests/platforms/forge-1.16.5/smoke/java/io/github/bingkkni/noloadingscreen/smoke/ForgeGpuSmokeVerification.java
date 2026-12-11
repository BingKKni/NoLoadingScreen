package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.PlaceholderMining;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import java.lang.reflect.Method;
import java.util.OptionalLong;
import net.minecraft.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.gui.screen.DirtMessageScreen;
import net.minecraft.client.gui.screen.DownloadTerrainScreen;
import net.minecraft.client.gui.screen.MainMenuScreen;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.datafix.codec.DatapackCodec;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.util.registry.Registry;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.gen.settings.DimensionGeneratorSettings;

/**
 * Isolated real-GPU Java 8 closed-loop smoke verification for Forge 1.16.5:
 * 1) Real OpenGL window launch on Java 8 (1.8)
 * 2) Two-column options layout
 * 3) Singleplayer world creation without vanilla loading screen flash
 * 4) Interactive singleplayer SaveWorld (SavingWorldView)
 * 5) Singleplayer world reopen under Preload Mode with movement/look handoff & flight lock
 */
public final class ForgeGpuSmokeVerification {
	private static final String WORLD_NAME = "nls_1165_gpu_smoke";

	private enum Phase {
		WAIT_MAIN_MENU,
		RENDER_OPTIONS_SCREEN,
		WAIT_CREATE_WORLD,
		IN_CREATED_WORLD,
		WAIT_AFTER_FIRST_SAVE,
		WAIT_REOPEN_WORLD,
		IN_REOPENED_WORLD,
		DONE
	}

	private static Phase phase = Phase.WAIT_MAIN_MENU;
	private static boolean reentrant;
	private static int phaseFrames;
	private static boolean sawPlaceholderDuringLoad;
	private static boolean sawPreloadSession;
	private static boolean sawPromotedSession;
	private static boolean appliedPreloadInput;
	private static boolean testedPreloadMouse;
	private static boolean testedMountedMouse;
	private static boolean testedSaveMining;
	private static boolean sawPreloadMove;
	private static boolean sawPreloadChunk;
	private static boolean savedFlying;
	private static double savedX;
	private static double savedZ;
	private static float savedYRot;
	private static int preloadPulseTick;

	private ForgeGpuSmokeVerification() {}

	public static void sampleState(final Minecraft mc) {
		if (phase == Phase.DONE) return;
		try {
			observePreloadAndPlaceholder(mc);
		} catch (Throwable failure) {
			NoLoadingScreen.LOGGER.error("Forge1165GpuSmokeVerification FAILED while sampling in phase " + phase, failure);
			Runtime.getRuntime().halt(1);
		}
	}

	public static void onFrame(final Minecraft mc, final boolean renderLevel) {
		if (reentrant || phase == Phase.DONE) return;
		reentrant = true;
		try {
			step(mc, renderLevel);
		} catch (Throwable failure) {
			NoLoadingScreen.LOGGER.error("Forge1165GpuSmokeVerification FAILED in phase " + phase, failure);
			Runtime.getRuntime().halt(1);
		} finally {
			reentrant = false;
		}
	}

	private static void observePreloadAndPlaceholder(final Minecraft mc) {
		if (PlaceholderWorld.active()) {
			sawPlaceholderDuringLoad = true;
		}
		if (WorldPreload.active() || PlaceholderWorld.hasPreloadedTerrain()) {
			sawPreloadSession = true;
		}
		if (WorldPreload.isPromotedSession()) {
			sawPromotedSession = true;
		}
		if (phase == Phase.WAIT_AFTER_FIRST_SAVE && !testedSaveMining && SavingWorldView.retainingScene()) {
			verifySaveMining(mc);
		}
		if (phase == Phase.WAIT_REOPEN_WORLD && PlaceholderWorld.isPromotable()
			&& mc.level == null && mc.player == null && mc.screen == null && mc.getOverlay() == null
			&& mc.isWindowActive()) {
			if (!testedPreloadMouse || (sawPreloadChunk && !testedMountedMouse)) {
				verifyUnboundMouseCallbacks(mc);
				testedPreloadMouse = true;
				testedMountedMouse = sawPreloadChunk;
			}
		}
		if (phase == Phase.WAIT_REOPEN_WORLD && PlaceholderWorld.isPromotable() && PlaceholderWorld.bind()) {
			try {
				if (mc.player != null) {
					if (mc.level.hasChunk(MathHelper.floor(savedX) >> 4, MathHelper.floor(savedZ) >> 4)) {
						sawPreloadChunk = true;
					}
					mc.player.yRot = savedYRot + 35.0F;
					appliedPreloadInput = true;
					mc.options.keyUp.setDown(true);
					mc.options.keySprint.setDown(true);
					boolean pulseJump = (preloadPulseTick++ % 2) == 0;
					mc.options.keyJump.setDown(pulseJump);
					if (mc.player.abilities.flying != savedFlying) {
						throw new AssertionError("Flight stance changed during 1.16.5 preload");
					}
					if (Math.hypot(mc.player.getX() - savedX, mc.player.getZ() - savedZ) > 0.05) {
						sawPreloadMove = true;
					}
					WorldPreload.publishClientState(PlaceholderWorld.capturePromotedMotionState());
				}
			} finally {
				PlaceholderWorld.unbind();
			}
		}
		if (phase == Phase.WAIT_CREATE_WORLD || phase == Phase.WAIT_REOPEN_WORLD) {
			if (mc.screen instanceof WorldLoadProgressScreen || mc.screen instanceof DownloadTerrainScreen) {
				throw new AssertionError("Suppressed loading screen leaked onto mc.screen: " + mc.screen);
			}
		}
	}

	private static void verifyUnboundMouseCallbacks(final Minecraft mc) {
		Object savedGameMode = mc.gameMode;
		ClientPlayerEntity player = (ClientPlayerEntity) mc.getCameraEntity();
		float yaw = player.yRot;
		float pitch = player.xRot;
		try {
			long window = mc.getWindow().getWindow();
			Method press = mc.mouseHandler.getClass().getDeclaredMethod("onPress", long.class, int.class, int.class, int.class);
			press.setAccessible(true);
			for (int button = 0; button < 3; button++) {
				press.invoke(mc.mouseHandler, window, button, 1, 0);
				press.invoke(mc.mouseHandler, window, button, 0, 0);
			}
			Method scroll = mc.mouseHandler.getClass().getDeclaredMethod("onScroll", long.class, double.class, double.class);
			scroll.setAccessible(true);
			scroll.invoke(mc.mouseHandler, window, 0.0, 0.0);
			Method move = mc.mouseHandler.getClass().getDeclaredMethod("onMove", long.class, double.class, double.class);
			move.setAccessible(true);
			double x = mc.mouseHandler.xpos();
			double y = mc.mouseHandler.ypos();
			move.invoke(mc.mouseHandler, window, x, y);
			move.invoke(mc.mouseHandler, window, x + 32.0, y + (pitch > 0 ? -16.0 : 16.0));
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError("Unbound preload mouse callback failed", failure);
		}
		if (mc.level != null || mc.player != null || mc.gameMode != savedGameMode) {
			throw new AssertionError("Mouse callback leaked placeholder ownership");
		}
		if (player.yRot == yaw || player.xRot == pitch || mc.getCameraEntity() != player) {
			throw new AssertionError("Unbound cursor movement did not turn the preload camera player");
		}
		ActiveRenderInfo camera = new ActiveRenderInfo();
		camera.setup(PlaceholderWorld.currentLevel(), player, false, false, 1.0F);
		if (camera.getYRot() != player.yRot || camera.getXRot() != player.xRot) {
			throw new AssertionError("Preload camera did not follow the player's rotation");
		}
		NoLoadingScreen.LOGGER.info("[gpu-smoke] Unbound preload mouse callbacks passed");
	}

	private static void verifySaveMining(final Minecraft mc) {
		if (!PlaceholderWorld.bind()) return;
		try {
			if (mc.screen != null || mc.getOverlay() != null || !mc.isWindowActive() || !mc.mouseHandler.isMouseGrabbed()) return;
			if (!(mc.player.connection.getConnection() instanceof PlaceholderConnection)) {
				throw new AssertionError("Save scene must use an offline connection");
			}
			BlockPos target = mc.player.blockPosition().below();
			GameType mode = mc.gameMode.getPlayerMode();
			float pitch = mc.player.xRot;
			try {
				mc.player.xRot = 90.0F;
				mc.gameMode.setLocalMode(GameType.SURVIVAL);
				mc.level.setBlock(target, Blocks.DIRT.defaultBlockState(), 3);
				KeyBinding.click(mc.options.keyAttack.getKey());
				PlaceholderWorld.handleSafeKeybinds();
				if (!mc.gameMode.isDestroying() || mc.level.getBlockState(target).getBlock() != Blocks.DIRT) {
					throw new AssertionError("Survival click must start mining without instantly breaking dirt");
				}
				PlaceholderMining.tick(mc);
				if (mc.gameMode.isDestroying()) throw new AssertionError("Released attack must stop mining");
				mc.options.keyAttack.setDown(true);
				for (int i = 0; i < 120 && mc.level.getBlockState(target).getBlock() == Blocks.DIRT; i++) {
					PlaceholderMining.tick(mc);
				}
				if (mc.level.getBlockState(target).getBlock() == Blocks.DIRT) {
					throw new AssertionError("Held survival attack did not break the retained block");
				}
				mc.gameMode.setLocalMode(GameType.CREATIVE);
				mc.level.setBlock(target, Blocks.STONE.defaultBlockState(), 3);
				KeyBinding.click(mc.options.keyAttack.getKey());
				PlaceholderWorld.handleSafeKeybinds();
				if (mc.level.getBlockState(target).getBlock() == Blocks.STONE) {
					throw new AssertionError("Creative click did not break the retained block immediately");
				}
				testedSaveMining = true;
				NoLoadingScreen.LOGGER.info("[gpu-smoke] Offline survival and creative mining passed");
			} finally {
				mc.options.keyAttack.setDown(false);
				PlaceholderMining.stop(mc);
				mc.gameMode.setLocalMode(mode);
				mc.player.xRot = pitch;
			}
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	private static void releaseMovementKeys(final Minecraft mc) {
		mc.options.keyUp.setDown(false);
		mc.options.keySprint.setDown(false);
		mc.options.keyJump.setDown(false);
	}

	private static void step(final Minecraft mc, final boolean renderLevel) {
		observePreloadAndPlaceholder(mc);

		// Do not trigger top-level world lifecycle actions from nested LoadingWaitLoop frames.
		if (LoadingWaitLoop.active()) return;

		switch (phase) {
			case WAIT_MAIN_MENU:
				if (mc.getOverlay() == null && mc.screen instanceof MainMenuScreen) {
					String javaSpec = System.getProperty("java.specification.version");
					if (!"1.8".equals(javaSpec)) {
						throw new AssertionError("GPU smoke must run on Java 1.8, got " + javaSpec);
					}
					NoLoadingScreen.LOGGER.info(
						"[gpu-smoke] MainMenuScreen reached on Java {} ({})",
						System.getProperty("java.version"),
						System.getProperty("java.home")
					);
					if (!SettingsCommand.execute("/nls") || !(mc.screen instanceof NoLoadingScreenOptionsScreen)) {
						throw new AssertionError("/nls failed to open NoLoadingScreenOptionsScreen");
					}
					phase = Phase.RENDER_OPTIONS_SCREEN;
					phaseFrames = 0;
				}
				break;

			case RENDER_OPTIONS_SCREEN:
				if (!(mc.screen instanceof NoLoadingScreenOptionsScreen)) {
					throw new AssertionError("Expected NoLoadingScreenOptionsScreen, got " + mc.screen);
				}
				phaseFrames++;
				if (phaseFrames >= 6) {
					NoLoadingScreenOptionsScreen optionsScreen = (NoLoadingScreenOptionsScreen) mc.screen;
					if (optionsScreen.children().size() != 9
						|| !(optionsScreen.children().get(0) instanceof Button)
						|| !(optionsScreen.children().get(1) instanceof Button)) {
						throw new AssertionError("Expected eight options and a Done button");
					}
					Button left = (Button) optionsScreen.children().get(0);
					Button right = (Button) optionsScreen.children().get(1);
					if (left.y != right.y || left.x + left.getWidth() > right.x) {
						throw new AssertionError("Options must occupy two separate columns");
					}
					optionsScreen.onClose();
					if (!(mc.screen instanceof MainMenuScreen)) {
						throw new AssertionError("Closing options screen did not return to MainMenuScreen");
					}
					NoLoadingScreen.LOGGER.info("[gpu-smoke] Verified two-column options layout");

					NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
					cfg.enabled = true;
					cfg.overlayEnterWorld = true;
					cfg.loadWorld = true;
					cfg.preloadMode = false;
					cfg.loadNewDimension = true;
					cfg.saveWorld = true;
					cfg.save();

					sawPlaceholderDuringLoad = false;

					DynamicRegistries.Impl registries = DynamicRegistries.builtin();
					WorldSettings worldSettings = new WorldSettings(
						WORLD_NAME,
						GameType.CREATIVE,
						false,
						Difficulty.PEACEFUL,
						true,
						new GameRules(),
						DatapackCodec.DEFAULT
					);
					DimensionGeneratorSettings genSettings = DimensionGeneratorSettings.makeDefault(
						registries.registryOrThrow(Registry.DIMENSION_TYPE_REGISTRY),
						registries.registryOrThrow(Registry.BIOME_REGISTRY),
						registries.registryOrThrow(Registry.NOISE_GENERATOR_SETTINGS_REGISTRY)
					).withSeed(false, OptionalLong.of(1165013L));

					phase = Phase.WAIT_CREATE_WORLD;
					phaseFrames = 0;
					mc.createLevel(WORLD_NAME, worldSettings, registries, genSettings);
				}
				break;

			case WAIT_CREATE_WORLD:
				if (mc.level != null
					&& mc.player != null
					&& !PlaceholderWorld.active()
					&& !NoLoadingScreen.isLoading()) {
					if (!sawPlaceholderDuringLoad) {
						throw new AssertionError("PlaceholderWorld never activated during singleplayer world creation");
					}
					phase = Phase.IN_CREATED_WORLD;
					phaseFrames = 0;
				}
				break;

			case IN_CREATED_WORLD:
				phaseFrames++;
				if (phaseFrames >= 20) {
					int renderedChunks = SceneRenderer.countRenderedSections(mc);
					if (renderedChunks <= 0) {
						throw new AssertionError("Expected rendered chunks > 0 in created world, got " + renderedChunks);
					}
					savedX = mc.player.getX();
					savedZ = mc.player.getZ();
					savedYRot = mc.player.yRot;
					savedFlying = mc.player.abilities.flying;
					NoLoadingScreen.LOGGER.info(
						"[gpu-smoke] In-world GPU check passed (renderedChunks={}, pos={})",
						Integer.valueOf(renderedChunks),
						mc.player.position()
					);
					phase = Phase.WAIT_AFTER_FIRST_SAVE;
					phaseFrames = 0;
					mc.level.disconnect();
					mc.clearLevel(new DirtMessageScreen(new TranslationTextComponent("menu.savingLevel")));
					mc.setScreen(new MainMenuScreen());
				}
				break;

			case WAIT_AFTER_FIRST_SAVE:
				if (mc.level == null && mc.screen instanceof MainMenuScreen) {
					if (!testedSaveMining) throw new AssertionError("Save mining fixture did not run");
					NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
					cfg.preloadMode = true;
					cfg.loadWorld = true;
					cfg.save();

					sawPlaceholderDuringLoad = false;
					sawPreloadSession = false;
					sawPromotedSession = false;
					appliedPreloadInput = false;
					sawPreloadMove = false;
					sawPreloadChunk = false;
					testedPreloadMouse = false;
					preloadPulseTick = 0;
					phase = Phase.WAIT_REOPEN_WORLD;
					phaseFrames = 0;
					mc.loadLevel(WORLD_NAME);
				}
				break;

			case WAIT_REOPEN_WORLD:
				if (mc.level != null
					&& mc.player != null
					&& !PlaceholderWorld.active()
					&& !WorldPreload.active()
					&& !NoLoadingScreen.isLoading()) {
					releaseMovementKeys(mc);
					if (!sawPreloadSession || !sawPromotedSession) {
						throw new AssertionError(
							"Preload reopen did not trigger preload/promotion: preloaded="
								+ sawPreloadSession + " promoted=" + sawPromotedSession
						);
					}
					if (!testedPreloadMouse || !testedMountedMouse) {
						throw new AssertionError("Preload mouse rotation was not exercised before and after terrain mounted");
					}
					if (!sawPreloadChunk || !sawPreloadMove || !appliedPreloadInput) {
						throw new AssertionError("Preload must mount saved terrain and allow movement before promotion: terrain="
							+ sawPreloadChunk + " moved=" + sawPreloadMove + " input=" + appliedPreloadInput);
					}
					phase = Phase.IN_REOPENED_WORLD;
					phaseFrames = 0;
				}
				break;

			case IN_REOPENED_WORLD:
				phaseFrames++;
				if (phaseFrames >= 15 && SceneRenderer.countRenderedSections(mc) > 0) {
					float yawDelta = Math.abs(MathHelper.wrapDegrees(mc.player.yRot - (savedYRot + 35.0F)));
					if (appliedPreloadInput && yawDelta > 10.0F) {
						throw new AssertionError("1.16.5 preload yaw snapped back; got " + mc.player.yRot);
					}
					if (sawPreloadMove && Math.hypot(mc.player.getX() - savedX, mc.player.getZ() - savedZ) <= 0.01) {
						throw new AssertionError("1.16.5 preloaded movement snapped back to saved spawn");
					}
					phase = Phase.DONE;
					releaseMovementKeys(mc);
					mc.level.disconnect();
					mc.clearLevel(new DirtMessageScreen(new TranslationTextComponent("menu.savingLevel")));
					mc.setScreen(new MainMenuScreen());
					NoLoadingScreen.LOGGER.info("Forge1165GpuSmokeVerification PASSED");
					System.out.println("Forge1165GpuSmokeVerification PASSED");
					mc.stop();
				}
				break;

			default:
				break;
		}
	}
}
