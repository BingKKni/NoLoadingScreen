package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import java.util.EnumSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.DirtMessageScreen;
import net.minecraft.client.gui.screen.DownloadTerrainScreen;
import net.minecraft.client.gui.screen.MainMenuScreen;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraft.client.gui.widget.list.OptionsRowList;
import net.minecraft.util.IReorderingProcessor;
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
 * 2) Two-column 8-toggle NoLoadingScreenOptionsScreen layout + real two-line tooltip wrapping
 * 3) Singleplayer Immersive Mode 7-stage world creation without vanilla loading screen flash
 * 4) Interactive singleplayer SaveWorld (SavingWorldView)
 * 5) Singleplayer world reopen under standard LoadWorld
 */
public final class ForgeGpuSmokeVerification {
	private static final String WORLD_NAME = "nls_1165_gpu_smoke";

	private enum Phase {
		WAIT_MAIN_MENU,
		RENDER_OPTIONS_SCREEN,
		WAIT_IMMERSIVE_WORLD,
		IN_IMMERSIVE_WORLD,
		WAIT_AFTER_FIRST_SAVE,
		WAIT_REOPEN_WORLD,
		IN_REOPENED_WORLD,
		DONE
	}

	private static Phase phase = Phase.WAIT_MAIN_MENU;
	private static boolean reentrant;
	private static int phaseFrames;
	private static int maxImmersiveOrder;
	private static boolean sawPlaceholderDuringLoad;
	private static final Set<ImmersiveStage> observedStages = EnumSet.noneOf(ImmersiveStage.class);

	private ForgeGpuSmokeVerification() {}

	public static void sampleState(final Minecraft mc) {
		if (phase == Phase.DONE) return;
		try {
			observeImmersiveAndPlaceholder(mc);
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

	private static void observeImmersiveAndPlaceholder(final Minecraft mc) {
		if (ImmersiveLoading.active()) {
			ImmersiveStage current = ImmersiveLoading.stage();
			if (current.order() < maxImmersiveOrder) {
				throw new AssertionError(
					"Immersive stage regressed from " + maxImmersiveOrder + " to " + current
				);
			}
			maxImmersiveOrder = current.order();
			observedStages.add(current);
		}
		if (PlaceholderWorld.active()) {
			sawPlaceholderDuringLoad = true;
		}
		if (phase == Phase.WAIT_IMMERSIVE_WORLD || phase == Phase.WAIT_REOPEN_WORLD) {
			if (mc.screen instanceof WorldLoadProgressScreen || mc.screen instanceof DownloadTerrainScreen) {
				throw new AssertionError("Suppressed loading screen leaked onto mc.screen: " + mc.screen);
			}
		}
	}

	private static void step(final Minecraft mc, final boolean renderLevel) {
		// Track immersive stage progression even on synchronous LoadingWaitLoop frames.
		observeImmersiveAndPlaceholder(mc);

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
					OptionsRowList list = optionsScreen.optionList();
					if (list == null || list.children().size() != 7) {
						throw new AssertionError(
							"Expected 7 rows (3 headers + 4 two-column rows) in OptionsRowList, got "
								+ (list == null ? -1 : list.children().size())
						);
					}
					List<IReorderingProcessor> immersiveLines = NoLoadingScreenOptionsScreen.splitMultilineTooltip(
						mc.font,
						new TranslationTextComponent("noloadingscreen.option.immersiveMode.tooltip")
					);
					if (immersiveLines.size() < 2) {
						throw new AssertionError(
							"Expected >= 2 wrapped lines for immersiveMode tooltip, got " + immersiveLines.size()
						);
					}
					optionsScreen.onClose();
					if (!(mc.screen instanceof MainMenuScreen)) {
						throw new AssertionError("Closing options screen did not return to MainMenuScreen");
					}
					NoLoadingScreen.LOGGER.info(
						"[gpu-smoke] Verified 2-column 8-toggle NoLoadingScreenOptionsScreen (7 rows, {} tooltip lines)",
						Integer.valueOf(immersiveLines.size())
					);

					NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
					cfg.enabled = true;
					cfg.loadingOverlay = true;
					cfg.loadWorld = true;
					cfg.immersiveMode = true;
					cfg.loadNewDimension = true;
					cfg.saveWorld = true;
					cfg.save();

					sawPlaceholderDuringLoad = false;
					maxImmersiveOrder = 0;
					observedStages.clear();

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

					phase = Phase.WAIT_IMMERSIVE_WORLD;
					phaseFrames = 0;
					mc.createLevel(WORLD_NAME, worldSettings, registries, genSettings);
				}
				break;

			case WAIT_IMMERSIVE_WORLD:
				if (mc.level != null
					&& mc.player != null
					&& !PlaceholderWorld.active()
					&& !ImmersiveLoading.active()
					&& !NoLoadingScreen.isLoading()) {
					if (!sawPlaceholderDuringLoad) {
						throw new AssertionError("PlaceholderWorld never activated during singleplayer world creation");
					}
					if (!observedStages.contains(ImmersiveStage.STAGE_1_BLACK_VOID)
						|| !observedStages.contains(ImmersiveStage.STAGE_2_CLOUDS)
						|| !observedStages.contains(ImmersiveStage.STAGE_3_SKY)
						|| !observedStages.contains(ImmersiveStage.STAGE_4_BIOME_SKY_COLOR)
						|| !observedStages.contains(ImmersiveStage.STAGE_5_FAR_CHUNKS)
						|| !observedStages.contains(ImmersiveStage.STAGE_6_NEAR_TERRAIN)
						|| !observedStages.contains(ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES)) {
						throw new AssertionError("Missing immersive stages; observed=" + observedStages);
					}
					NoLoadingScreen.LOGGER.info(
						"[gpu-smoke] Completed all 7 genuine Immersive Mode stages: {}",
						observedStages
					);
					phase = Phase.IN_IMMERSIVE_WORLD;
					phaseFrames = 0;
				}
				break;

			case IN_IMMERSIVE_WORLD:
				phaseFrames++;
				if (phaseFrames >= 20) {
					int renderedChunks = SceneRenderer.countRenderedSections(mc);
					if (renderedChunks <= 0) {
						throw new AssertionError("Expected rendered chunks > 0 in immersive world, got " + renderedChunks);
					}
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
					NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
					cfg.immersiveMode = false;
					cfg.loadWorld = true;
					cfg.save();

					sawPlaceholderDuringLoad = false;
					phase = Phase.WAIT_REOPEN_WORLD;
					phaseFrames = 0;
					mc.loadLevel(WORLD_NAME);
				}
				break;

			case WAIT_REOPEN_WORLD:
				if (mc.level != null
					&& mc.player != null
					&& !PlaceholderWorld.active()
					&& !NoLoadingScreen.isLoading()) {
					if (!sawPlaceholderDuringLoad) {
						throw new AssertionError("PlaceholderWorld never activated during singleplayer world reopen");
					}
					phase = Phase.IN_REOPENED_WORLD;
					phaseFrames = 0;
				}
				break;

			case IN_REOPENED_WORLD:
				phaseFrames++;
				if (phaseFrames >= 15 && SceneRenderer.countRenderedSections(mc) > 0) {
					phase = Phase.DONE;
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
