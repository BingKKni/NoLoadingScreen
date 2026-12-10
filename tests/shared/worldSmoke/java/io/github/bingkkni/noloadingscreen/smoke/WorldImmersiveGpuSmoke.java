package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.verification.ReleaseArtifactVerification;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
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
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Shared real integrated-server creation, save ownership, and immersive reopen acceptance. */
public final class WorldImmersiveGpuSmoke {
	private enum Stage {
		BOOT,
		OPTIONS_RENDER,
		CREATE,
		JOIN,
		SETTLE,
		SYNC,
		REOPEN_IMMERSIVE,
		VERIFY_IMMERSIVE,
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
	private static int highestImmersiveOrder;
	private static final Set<ImmersiveStage> seenImmersiveStages = EnumSet.noneOf(ImmersiveStage.class);

	private WorldImmersiveGpuSmoke() {}

	public static void afterFrame(final Minecraft client) throws Exception {
		if (stage == Stage.VERIFY_IMMERSIVE) {
			observeImmersiveStage(client);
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
					NoLoadingScreenConfig.get().loadingOverlay = true;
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
					if (!savedConfig.loadingOverlay || !savedConfig.joinServer) throw new AssertionError("Settings values did not persist");
					NoLoadingScreen.LOGGER.info("WorldImmersiveGpuSmoke: NoLoadingScreenOptionsScreen rendered {} frames cleanly", Integer.valueOf(optionFrames));
					NoLoadingScreenConfig.get().enabled = true;
					NoLoadingScreenConfig.get().loadWorld = true;
					NoLoadingScreenConfig.get().saveWorld = true;
					NoLoadingScreenConfig.get().immersiveMode = false;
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
						marker.setCustomName(Component.literal("NlsImmersiveMarker"));
						serverLevel.addFreshEntity(marker);
						player.getInventory().setSelectedSlot(0);
						player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
						// Keep the saved health marker stable under vanilla natural regeneration.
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
					WorldLifecycleProbe.expectSave();
					client.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
					client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")), false);
					ClientUi.setScreen(client, new TitleScreen());
					if (!Files.isRegularFile(Path.of("saves", folder, "level.dat"))) {
						throw new AssertionError("World was not saved to isolated saves directory");
					}
					WorldLifecycleProbe.verifySave();
					stage = Stage.REOPEN_IMMERSIVE;
				}
				case REOPEN_IMMERSIVE -> {
					WorldLifecycleProbe.beginImmersive();
					NoLoadingScreenConfig.get().immersiveMode = true;
					highestImmersiveOrder = 0;
					seenImmersiveStages.clear();
					stage = Stage.VERIFY_IMMERSIVE;
                    attachmentWaitStartNs = 0L;
					client.createWorldOpenFlows().openWorld(folder, () -> {
						throw new AssertionError("Immersive reopen cancelled");
					});
					observeImmersiveStage(client);
				}
				case VERIFY_IMMERSIVE -> {
					if (client.player == null || client.level == null || PlaceholderWorld.active()
						|| ImmersiveLoading.active()
						|| !client.player.connection.hasClientLoaded() || client.player.tickCount < 25) {
						return;
					}
                    if (attachmentWaitStartNs == 0L) attachmentWaitStartNs = now;
					ItemStack inventory = client.player.getInventory().getItem(0);
					if (!inventory.is(Items.DIAMOND) || inventory.getCount() != 7 || client.player.getHealth() != 13.0F) {
						throw new AssertionError("Saved player mismatch: inventory=" + inventory + " health=" + client.player.getHealth());
					}
					if (!client.level.getBlockState(anvilPos).is(Blocks.ANVIL)) {
						throw new AssertionError("Deferred Anvil missing after Stage 7");
					}
					if (!client.level.getBlockState(grassPos).is(Blocks.SHORT_GRASS)) {
						throw new AssertionError("Deferred ShortGrass missing after Stage 7");
					}
					if (!client.level.getBlockState(flowerPos).is(Blocks.POPPY)) {
						throw new AssertionError("Deferred Poppy missing after Stage 7");
					}
					boolean sawNamedEntity = false;
					for (var entity : client.level.entitiesForRendering()) {
						if (entity.getCustomName() != null && "NlsImmersiveMarker".equals(entity.getCustomName().getString())) {
							sawNamedEntity = true;
							break;
						}
					}
					if (!sawNamedEntity) {
                        // Vanilla may start tracking after the client-loaded acknowledgement reaches the server.
                        if (now - attachmentWaitStartNs < 10_000_000_000L) return;
						throw new AssertionError("Deferred entity custom-name metadata absent ten seconds after immersive completion");
					}
                    WorldLifecycleProbe.verifyImmersive();
                    NoLoadingScreen.LOGGER.info("[world-gpu] saved entity observed {}ms after readiness", (now - attachmentWaitStartNs) / 1_000_000L);
					finish(client);
				}
				default -> throw new AssertionError(stage);
			}
		} finally {
			nested = false;
		}
	}

	private static void observeImmersiveStage(final Minecraft client) {
		ImmersiveStage current = ImmersiveLoading.stage();
		if (current != ImmersiveStage.INACTIVE) {
			if (current.order() < highestImmersiveOrder) {
				throw new AssertionError("Immersive stage regressed from " + highestImmersiveOrder + " to " + current);
			}
			highestImmersiveOrder = current.order();
			seenImmersiveStages.add(current);
			if (client.player != null && client.player.connection != null && client.player.connection.hasClientLoaded()) {
				throw new AssertionError("Client reported loaded prematurely during " + current);
			}
		}
	}

	private static void finish(final Minecraft client) {
		stage = Stage.DONE;
		NoLoadingScreenConfig.get().immersiveMode = false;
		WorldLifecycleProbe.expectSave();
		client.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
		client.disconnect(new TitleScreen(), false);
		WorldLifecycleProbe.verifySave();
		NoLoadingScreen.LOGGER.info("WorldImmersiveGpuSmoke PASSED; seenStages={}", seenImmersiveStages);
		client.stop();
	}
}
