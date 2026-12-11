package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.verification.ReleaseArtifactVerification;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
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

	private static Stage stage = Stage.BOOT;
	private static long startNs;
	private static long attachmentWaitStartNs;
	private static int optionFrames;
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
					NoLoadingScreenConfig.get().preloadMode = false;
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
					if (client.level == null || client.player == null || PlaceholderWorld.active()) return;
					startNs = now;
					stage = Stage.SETTLE;
				}
				case SETTLE -> {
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
					if (client.player == null || client.level == null || PlaceholderWorld.active()
						|| WorldPreload.active()
						|| !client.player.connection.hasClientLoaded() || client.player.tickCount < 25) {
						return;
					}
					releaseMovementKeys(client);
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
