package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderInteraction;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientReadiness;
import io.github.bingkkni.noloadingscreen.core.platform.PlaceholderMining;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldPreset;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.gui.ModListScreen;
import net.minecraftforge.client.gui.widget.ModListWidget;

/** Real-GPU Java 17 coverage for Forge 1.18.2 UI, hand interpolation, offline mining, and off-origin preload. */
public final class WorldImmersiveGpuSmoke {
	private enum Stage {
		BOOT,
		MOD_LIST_RENDER,
		OPTIONS_RENDER,
		JOIN,
		SETTLE,
		SYNC,
		REOPEN_PRELOAD,
		VERIFY_PRELOAD,
		DONE
	}

	private static Stage stage = Stage.BOOT;
	private static long startNs;
	private static int optionFrames;
	private static boolean nested;
	private static boolean sawPlaceholderDuringCreate;
	private static String folder;
	private static final AtomicBoolean markerApplied = new AtomicBoolean();
	private static BlockPos anvilPos;
	private static BlockPos grassPos;
	private static BlockPos flowerPos;
	private static boolean sawPreloadSession;
	private static boolean sawPromotedSession;
	private static boolean appliedPreloadInput;
	private static boolean sawPreloadMove;
	private static boolean savedFlying;
	private static double savedX;
	private static double savedZ;
	private static float savedYRot;
	private static int preloadPulseTick;
	private static boolean testedSavingInteraction;
	private static boolean sawPreloadedChunk;

	private WorldImmersiveGpuSmoke() {}

	public static void afterFrame(final Minecraft client) throws Exception {
		if (PlaceholderWorld.active()) {
			sawPlaceholderDuringCreate = true;
		}
		if (SavingWorldView.visible() && !testedSavingInteraction) verifySavingInteraction(client);
		if (stage == Stage.JOIN && PlaceholderWorld.bind()) {
			try {
				client.player.turn(2.0, 0.5);
			} finally {
				PlaceholderWorld.unbind();
			}
		}
		if (stage == Stage.VERIFY_PRELOAD) {
			observePreload(client);
		}
		if (stage == Stage.JOIN || stage == Stage.VERIFY_PRELOAD) {
			if (client.screen instanceof LevelLoadingScreen || client.screen instanceof ReceivingLevelScreen) {
				throw new AssertionError("Suppressed loading screen leaked onto client.screen: " + client.screen);
			}
		}
		if (nested || stage == Stage.DONE || LoadingWaitLoop.active() || client.getOverlay() != null) return;
		long now = System.nanoTime();
		nested = true;
		try {
			switch (stage) {
				case BOOT -> {
					if (Runtime.version().feature() != 17) {
						throw new AssertionError("Real-GPU smoke test must run on Java 17, got Java " + Runtime.version().feature());
					}
					if (!(client.screen instanceof TitleScreen)) return;
					if (startNs == 0L) {
						startNs = now;
						return;
					}
					if (now - startNs < 1_000_000_000L) return;
					if (client.level != null) throw new AssertionError("Smoke test must not start inside a world");
					ModListScreen mods = new ModListScreen(client.screen);
					client.setScreen(mods);
					ModListWidget list = (ModListWidget) mods.children().stream()
						.filter(child -> child instanceof ModListWidget).findFirst().orElseThrow();
					mods.setSelected(list.children().stream()
						.filter(entry -> NoLoadingScreen.MOD_ID.equals(entry.getInfo().getModId())).findFirst().orElseThrow());
					optionFrames = 0;
					stage = Stage.MOD_LIST_RENDER;
				}
				case MOD_LIST_RENDER -> {
					if (++optionFrames < 6) return;
					NoLoadingScreen.LOGGER.info("[world-gpu] Forge mod-list logo rendered cleanly");
					client.setScreen(new NoLoadingScreenOptionsScreen(new TitleScreen()));
					optionFrames = 0;
					stage = Stage.OPTIONS_RENDER;
				}
				case OPTIONS_RENDER -> {
					if (!(client.screen instanceof NoLoadingScreenOptionsScreen optionsScreen)) {
						throw new AssertionError("Expected NoLoadingScreenOptionsScreen to be mounted");
					}
					optionFrames++;
					if (optionFrames < 6) return;
					optionsScreen.onClose();
					if (!Files.isRegularFile(Path.of("config", "noloadingscreen.json"))) {
						throw new AssertionError("Closing NoLoadingScreenOptionsScreen did not persist config/noloadingscreen.json");
					}
					NoLoadingScreen.LOGGER.info(
						"WorldPreloadGpuSmoke: 1.18.2 NoLoadingScreenOptionsScreen rendered {} frames cleanly",
						Integer.valueOf(optionFrames)
					);
					NoLoadingScreenConfig.get().enabled = true;
					NoLoadingScreenConfig.get().loadWorld = true;
					NoLoadingScreenConfig.get().saveWorld = true;
					NoLoadingScreenConfig.get().preloadMode = new NoLoadingScreenConfig().preloadMode;
					if (!NoLoadingScreenConfig.get().preloadMode) throw new AssertionError("Preload must be enabled by default");

					folder = "nls_1182_gpu_smoke_" + System.currentTimeMillis();
					RegistryAccess.Frozen registries = RegistryAccess.BUILTIN.get();
					LevelSettings settings = new LevelSettings(
						folder,
						GameType.CREATIVE,
						false,
						Difficulty.NORMAL,
						true,
						new GameRules(),
						DataPackConfig.DEFAULT
					);
					WorldGenSettings genSettings = WorldPreset.NORMAL.create(registries, 314159265L, false, false);
					sawPlaceholderDuringCreate = false;
					stage = Stage.JOIN;
					client.createLevel(folder, settings, registries, genSettings);
				}
				case JOIN -> {
					if (client.level == null || client.player == null || PlaceholderWorld.active()) return;
					if (!sawPlaceholderDuringCreate) {
						throw new AssertionError("PlaceholderWorld did not activate during singleplayer world creation");
					}
					startNs = now;
					stage = Stage.SETTLE;
				}
				case SETTLE -> {
					if (now - startNs < 1_500_000_000L) return;
					IntegratedServer server = client.getSingleplayerServer();
					UUID id = client.player.getUUID();
					server.execute(() -> {
						ServerPlayer player = server.getPlayerList().getPlayer(id);
						ServerLevel serverLevel = player.getLevel();
						serverLevel.getChunk(32, -32);
						int height = serverLevel.getHeight(Heightmap.Types.MOTION_BLOCKING, 512, -512);
						player.teleportTo(512.5, height, -511.5);
						BlockPos base = player.blockPosition();
						for (int x = 1; x <= 4; x++) {
							for (int y = 0; y <= 2; y++) {
								serverLevel.setBlockAndUpdate(base.east(x).above(y), Blocks.AIR.defaultBlockState());
							}
						}
						serverLevel.setBlockAndUpdate(base.east(2).below(), Blocks.STONE.defaultBlockState());
						serverLevel.setBlockAndUpdate(base.east(3).below(), Blocks.GRASS_BLOCK.defaultBlockState());
						serverLevel.setBlockAndUpdate(base.east(4).below(), Blocks.GRASS_BLOCK.defaultBlockState());
						anvilPos = base.east(2);
						grassPos = base.east(3);
						flowerPos = base.east(4);
						serverLevel.setBlockAndUpdate(anvilPos, Blocks.ANVIL.defaultBlockState());
						serverLevel.setBlockAndUpdate(grassPos, Blocks.GRASS.defaultBlockState());
						serverLevel.setBlockAndUpdate(flowerPos, Blocks.POPPY.defaultBlockState());
						ArmorStand marker = new ArmorStand(serverLevel, base.getX() + 2.5, base.getY(), base.getZ() + 2.5);
						marker.setNoGravity(true);
						marker.setCustomName(new TextComponent("NlsPreloadMarker"));
						serverLevel.addFreshEntity(marker);
						player.getInventory().selected = 0;
						player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
						player.setHealth(13.0F);
						markerApplied.set(true);
					});
					stage = Stage.SYNC;
				}
				case SYNC -> {
					if (now - startNs > 45_000_000_000L) {
						throw new AssertionError("Marker sync timed out: pos=" + client.player.position()
							+ " item=" + client.player.getInventory().getItem(0) + " health=" + client.player.getHealth()
							+ " target=" + (anvilPos == null ? "missing" : client.level.getBlockState(anvilPos)));
					}
					if (!markerApplied.get()
						|| client.player.getInventory().getItem(0).getCount() != 7
						|| anvilPos == null || !client.level.getBlockState(anvilPos).is(Blocks.ANVIL)) {
						return;
					}
					savedX = client.player.getX();
					savedZ = client.player.getZ();
					savedYRot = client.player.getYRot();
					savedFlying = client.player.getAbilities().flying;
					client.level.disconnect();
					client.clearLevel(new GenericDirtMessageScreen(new TranslatableComponent("menu.savingLevel")));
					client.setScreen(new TitleScreen());
					if (!Files.isRegularFile(Path.of("saves", folder, "level.dat"))) {
						throw new AssertionError("World was not saved to isolated saves directory");
					}
					if (!testedSavingInteraction) throw new AssertionError("Saving interaction was not exercised");
					stage = Stage.REOPEN_PRELOAD;
				}
				case REOPEN_PRELOAD -> {
					if (client.level != null || !(client.screen instanceof TitleScreen)) return;
					sawPreloadSession = false;
					sawPromotedSession = false;
					appliedPreloadInput = false;
					sawPreloadMove = false;
					preloadPulseTick = 0;
					stage = Stage.VERIFY_PRELOAD;
					client.loadLevel(folder);
					observePreload(client);
				}
				case VERIFY_PRELOAD -> {
					if (client.player == null
						|| client.level == null
						|| PlaceholderWorld.active()
						|| WorldPreload.active()
						|| !ClientReadiness.loaded(client.player)
						|| client.player.tickCount < 25) {
						return;
					}
					releaseMovementKeys(client);
					if (!sawPreloadSession || !sawPromotedSession) {
						throw new AssertionError("Preload reopen did not activate preload/promotion: preloaded=" + sawPreloadSession + " promoted=" + sawPromotedSession);
					}
					if (!sawPreloadedChunk || !sawPreloadMove || !appliedPreloadInput) {
						throw new AssertionError("Preload must mount terrain and accept movement away from the origin");
					}
					if (PlaceholderHandsSmoke.frames == 0 || PlaceholderHandsSmoke.fractionalFrames == 0) {
						throw new AssertionError("First-person hands never used fractional placeholder time");
					}
					float yawDelta = Math.abs(Mth.wrapDegrees(client.player.getYRot() - (savedYRot + 35.0F)));
					if (appliedPreloadInput && yawDelta > 10.0F) {
						throw new AssertionError("Preload look direction snapped back; got " + client.player.getYRot());
					}
					if (sawPreloadMove && Math.hypot(client.player.getX() - savedX, client.player.getZ() - savedZ) <= 0.01) {
						throw new AssertionError("Preloaded movement snapped back to saved spawn");
					}
					if (!client.level.getBlockState(anvilPos).is(Blocks.ANVIL)) {
						throw new AssertionError("Saved Anvil missing after preload");
					}
					if (!client.level.getBlockState(grassPos).is(Blocks.GRASS)) {
						throw new AssertionError("Saved Grass missing after preload");
					}
					if (!client.level.getBlockState(flowerPos).is(Blocks.POPPY)) {
						throw new AssertionError("Saved Poppy missing after preload");
					}
					boolean sawNamedEntity = false;
					for (Entity entity : client.level.entitiesForRendering()) {
						if (entity.getCustomName() != null && "NlsPreloadMarker".equals(entity.getCustomName().getString())) {
							sawNamedEntity = true;
							break;
						}
					}
					if (!sawNamedEntity) {
						throw new AssertionError("Saved entity custom-name metadata lost during preload handoff");
					}
					NoLoadingScreen.LOGGER.info("[world-gpu] 1.18.2 preload verified (moved={}, yawDelta={}, handFrames={})", Boolean.valueOf(sawPreloadMove), Float.valueOf(yawDelta), Integer.valueOf(PlaceholderHandsSmoke.frames));
					finish(client);
				}
				default -> throw new AssertionError(stage);
			}
		} finally {
			nested = false;
		}
	}

	private static void verifySavingInteraction(final Minecraft client) {
		if (anvilPos == null || !PlaceholderWorld.bind()) return;
		try {
			if (!client.level.getBlockState(anvilPos).is(Blocks.ANVIL)) {
				throw new AssertionError("Saving scene lost the retained mining target");
			}
			Vec3 aim = Vec3.atCenterOf(anvilPos).subtract(client.player.getEyePosition());
			client.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
			client.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, Math.hypot(aim.x, aim.z))));
			client.player.setOldPosAndRot();
			PlaceholderInteraction.swing(client.player);
			if (!client.level.getBlockState(anvilPos).isAir()) {
				throw new AssertionError("Saving scene did not allow local block destruction: hit="
					+ ((BlockHitResult) client.player.pick(client.gameMode.getPickRange(), 1.0F, false)).getBlockPos() + " target=" + anvilPos
					+ " pos=" + client.player.position() + " hand=" + client.player.getMainHandItem() + " mode=" + client.gameMode.getPlayerMode()
					+ " connection=" + client.player.connection.getConnection().getClass().getName());
			}
			client.player.getInventory().selected = 0;
			client.player.getInventory().setItem(0, new ItemStack(Items.STONE, 8));
			PlaceholderInteraction.placeBlock(client.player, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atBottomCenterOf(anvilPos), Direction.UP, anvilPos.below(), false));
			if (!client.level.getBlockState(anvilPos).is(Blocks.STONE)) {
				throw new AssertionError("Saving scene did not allow local block placement: hand=" + client.player.getMainHandItem()
					+ " base=" + client.level.getBlockState(anvilPos.below()) + " player=" + client.player.position()
					+ " target=" + anvilPos + " mayBuild=" + client.player.getAbilities().mayBuild);
			}
			client.gameMode.setLocalMode(GameType.SURVIVAL);
			client.player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
			PlaceholderInteraction.swing(client.player);
			if (client.level.getBlockState(anvilPos).isAir()) {
				throw new AssertionError("Survival mining bypassed vanilla block hardness");
			}
			client.options.keyAttack.setDown(true);
			try {
				for (int tick = 0; tick < 40 && !client.level.getBlockState(anvilPos).isAir(); tick++) {
					PlaceholderMining.tick();
				}
			} finally {
				client.options.keyAttack.setDown(false);
				PlaceholderMining.tick();
			}
			if (!client.level.getBlockState(anvilPos).isAir()) {
				throw new AssertionError("Held survival mining did not complete");
			}
			testedSavingInteraction = true;
			NoLoadingScreen.LOGGER.info("[world-gpu] Saving scene creative mining, survival mining, and placement passed");
		} finally {
			PlaceholderWorld.unbind();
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
					boolean pulseJump = (preloadPulseTick++ % 2) == 0;
					if (client.level.hasChunk(Mth.floor(savedX) >> 4, Mth.floor(savedZ) >> 4)) sawPreloadedChunk = true;
					client.options.keyJump.setDown(pulseJump);
					if (client.player.getAbilities().flying != savedFlying) {
						throw new AssertionError("Flight stance changed during preload");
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
		stage = Stage.DONE;
		releaseMovementKeys(client);
		NoLoadingScreenConfig.get().preloadMode = false;
		client.level.disconnect();
		client.clearLevel(new TitleScreen());
		NoLoadingScreen.LOGGER.info("NlsGpuSmokeVerification PASSED");
		client.stop();
	}
}
