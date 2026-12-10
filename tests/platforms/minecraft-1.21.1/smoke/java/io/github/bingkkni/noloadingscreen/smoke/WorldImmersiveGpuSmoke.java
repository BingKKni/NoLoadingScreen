package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientReadiness;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Isolated real-GPU smoke test for Minecraft 1.21.1 on JDK 21: Options UI, world create/save, and 7-stage immersive reopen. */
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
	private static int optionFrames;
	private static boolean nested;
	private static String folder;
	private static final AtomicBoolean markerApplied = new AtomicBoolean();
	private static BlockPos anvilPos;
	private static BlockPos grassPos;
	private static BlockPos flowerPos;
	private static int highestImmersiveOrder;
	private static boolean stage6UpdatesQueued;
	private static final Set<ImmersiveStage> seenImmersiveStages = EnumSet.noneOf(ImmersiveStage.class);

	private WorldImmersiveGpuSmoke() {}

	public static void afterFrame(final Minecraft client) throws Exception {
		if (stage == Stage.VERIFY_IMMERSIVE) {
			observeImmersiveStage(client);
		}
		if (nested || stage == Stage.DONE || client.getOverlay() != null) return;
		long now = System.nanoTime();
		nested = true;
		try {
			switch (stage) {
				case BOOT -> {
					if (Runtime.version().feature() != 21) {
						throw new AssertionError("Real-GPU smoke test must run on Java 21, got Java " + Runtime.version().feature());
					}
					if (!(client.screen instanceof TitleScreen)) return;
					if (startNs == 0L) {
						startNs = now;
						return;
					}
					if (now - startNs < 1_000_000_000L) return;
					if (client.level != null) throw new AssertionError("Smoke test must not start inside a world");
					client.setScreen(new NoLoadingScreenOptionsScreen(client.screen));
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
					NoLoadingScreen.LOGGER.info("WorldImmersiveGpuSmoke: 1.21.1 NoLoadingScreenOptionsScreen rendered {} frames cleanly", Integer.valueOf(optionFrames));
					NoLoadingScreenConfig.get().enabled = true;
					NoLoadingScreenConfig.get().loadWorld = true;
					NoLoadingScreenConfig.get().saveWorld = true;
					NoLoadingScreenConfig.get().immersiveMode = false;
					client.options.renderDistance().set(2);
					stage = Stage.CREATE;
					CreateWorldScreen.openFresh(client, client.screen);
				}
				case CREATE -> {
					if (!(client.screen instanceof CreateWorldScreen screen)) return;
					screen.getUiState().setName("NLS 1.21.1 GPU Smoke " + System.currentTimeMillis());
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
						BlockPos position = player.blockPosition();
						BlockPos base = new BlockPos((position.getX() >> 4) * 16 + 4, position.getY(), (position.getZ() >> 4) * 16 + 4);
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
						player.getInventory().selected = 0;
						player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
						player.setHealth(13.0F);
						ImmersivePacketGpuVerification.prepare(serverLevel, base);
						markerApplied.set(true);
					});
					stage = Stage.SYNC;
				}
				case SYNC -> {
					if (!markerApplied.get() || client.player.getHealth() != 13.0F || client.player.getInventory().getItem(0).getCount() != 7) {
						return;
					}
					client.level.disconnect();
					client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
					client.setScreen(new TitleScreen());
					if (!Files.isRegularFile(Path.of("saves", folder, "level.dat"))) {
						throw new AssertionError("World was not saved to isolated saves directory");
					}
					stage = Stage.REOPEN_IMMERSIVE;
				}
				case REOPEN_IMMERSIVE -> {
					NoLoadingScreenConfig.get().immersiveMode = true;
					highestImmersiveOrder = 0;
					seenImmersiveStages.clear();
					stage = Stage.VERIFY_IMMERSIVE;
					client.createWorldOpenFlows().openWorld(folder, () -> {
						throw new AssertionError("Immersive reopen cancelled");
					});
					observeImmersiveStage(client);
				}
				case VERIFY_IMMERSIVE -> {
					if (client.player == null || client.level == null || PlaceholderWorld.active()
						|| ImmersiveLoading.active()
						|| !ClientReadiness.loaded(client.player) || client.player.tickCount < 25) {
						return;
					}
					if (highestImmersiveOrder < ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order()) {
						throw new AssertionError("Immersive reopen did not traverse Stage 7: seen=" + seenImmersiveStages);
					}
					if (!stage6UpdatesQueued || !client.level.getBlockState(anvilPos).isAir()) {
						throw new AssertionError("Stage 7 restored an anvil over the later AIR update");
					}
					if (!client.level.getBlockState(grassPos).is(Blocks.SHORT_GRASS)) {
						throw new AssertionError("Deferred ShortGrass missing after Stage 7");
					}
					if (!client.level.getBlockState(flowerPos).is(Blocks.DANDELION)) {
						throw new AssertionError("Stage 7 lost the later flower update");
					}
					boolean sawNamedEntity = false;
					for (var entity : client.level.entitiesForRendering()) {
						if (entity.getCustomName() != null && "NlsImmersiveMarker".equals(entity.getCustomName().getString())) {
							sawNamedEntity = true;
							break;
						}
					}
					if (!sawNamedEntity) {
						throw new AssertionError("Deferred entity custom-name metadata lost during Stage 1-6 buffering");
					}
					ImmersivePacketGpuVerification.verifyFinal(client);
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
		ImmersivePacketGpuVerification.observe(client, current);
		if (current != ImmersiveStage.INACTIVE) {
			if (current.order() <= 4 && client.level != null && client.player != null && !PlaceholderWorld.active()) {
				int cx = client.player.getBlockX() >> 4;
				int cz = client.player.getBlockZ() >> 4;
				for (int z = cz - 2; z <= cz + 2; z++) {
					for (int x = cx - 2; x <= cx + 2; x++) {
						var chunk = client.level.getChunkSource().getChunk(x, z, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
						if (chunk == null) continue;
						for (var section : chunk.getSections()) {
							if (!section.hasOnlyAir()) throw new AssertionError("Terrain admitted before Stage 5 at " + x + "," + z);
						}
					}
				}
			}
			if (current.order() < highestImmersiveOrder) {
				throw new AssertionError("Immersive stage regressed from " + highestImmersiveOrder + " to " + current);
			}
			if (current == ImmersiveStage.STAGE_6_NEAR_TERRAIN && !stage6UpdatesQueued) {
				if (!client.level.getBlockState(anvilPos).isAir() || !client.level.getBlockState(flowerPos).isAir()) {
					throw new AssertionError("Near decorations reached the world before Stage 7");
				}
				boolean air = ImmersiveLoading.interceptClientboundPacket(
					new ClientboundBlockUpdatePacket(anvilPos, Blocks.AIR.defaultBlockState()), client.getConnection());
				boolean flower = ImmersiveLoading.interceptClientboundPacket(
					new ClientboundBlockUpdatePacket(flowerPos, Blocks.DANDELION.defaultBlockState()), client.getConnection());
				if (!air || !flower || !client.level.getBlockState(flowerPos).isAir()) {
					throw new AssertionError("Stage 6 did not retain authoritative block updates");
				}
				stage6UpdatesQueued = true;
			}
			highestImmersiveOrder = current.order();
			seenImmersiveStages.add(current);
			if (client.player != null && ClientReadiness.loaded(client.player)) {
				throw new AssertionError("Client reported loaded prematurely during " + current);
			}
		}
	}

	private static void finish(final Minecraft client) {
		stage = Stage.DONE;
		NoLoadingScreenConfig.get().immersiveMode = false;
		client.level.disconnect();
		client.disconnect(new TitleScreen());
		NoLoadingScreen.LOGGER.info("WorldImmersiveGpuSmoke PASSED; seenStages={}", seenImmersiveStages);
		client.stop();
	}
}
