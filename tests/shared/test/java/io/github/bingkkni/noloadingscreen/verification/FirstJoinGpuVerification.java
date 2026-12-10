package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Opt-in real first join, save round trip, and 7-stage immersive reopen verification in build/first-join-gpu. */
public final class FirstJoinGpuVerification {
	private enum Stage { BOOT, CREATE, JOIN, MEASURE, SYNC, REOPEN, VERIFY_IMMERSIVE_SAVE, DONE }

	private static Stage stage = Stage.BOOT;
	private static long start;
	private static long lastFrame;
	private static boolean nested;
	private static String folder;
	private static final List<Double> frames = new ArrayList<>();
	private static final AtomicBoolean markerApplied = new AtomicBoolean();
	private static BlockPos anvilPos;
	private static BlockPos grassPos;
	private static BlockPos flowerPos;
	private static int highestImmersiveOrder;
	private static final Set<ImmersiveStage> seenImmersiveStages = EnumSet.noneOf(ImmersiveStage.class);

	private FirstJoinGpuVerification() {}

	public static void afterFrame(Minecraft client) throws Exception {
		if (stage == Stage.VERIFY_IMMERSIVE_SAVE) {
			observeImmersiveStage(client);
		}
		if (nested || stage == Stage.DONE || !client.isGameLoadFinished() || client.gui.overlay() != null) return;
		long now = System.nanoTime();
		if (stage == Stage.MEASURE && lastFrame != 0) frames.add((now - lastFrame) / 1_000_000.0);
		lastFrame = now;
		nested = true;
		try {
			switch (stage) {
				case BOOT -> {
					if (start == 0) { start = now; return; }
					if (now - start < 1_500_000_000L) return;
					if (client.level != null) throw new AssertionError("Test may not start in a user world");
					NoLoadingScreenConfig.get().immersiveMode = false;
					stage = Stage.CREATE;
					CreateWorldScreen.openFresh(client, () -> { throw new AssertionError("World creation cancelled"); });
				}
				case CREATE -> {
					if (!(client.gui.screen() instanceof CreateWorldScreen screen)) return;
					screen.getUiState().setName("NLS isolated first join " + System.currentTimeMillis());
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
					stage = Stage.MEASURE;
					start = now;
					NoLoadingScreen.LOGGER.info("FirstJoinGpu: measuring first real world");
				}
				case MEASURE -> {
					long measureWindow = Boolean.getBoolean("nls.verify.profileOnly") ? 15_000_000_000L : 3_000_000_000L;
					if (now - start < measureWindow) return;
					frames.sort(Double::compare);
					NoLoadingScreen.LOGGER.info("FirstJoinGpu: frames={} p50={}ms p95={}ms p99={}ms max={}ms over50ms={}",
						frames.size(), percentile(.5), percentile(.95), percentile(.99), percentile(1), frames.stream().filter(f -> f > 50).count());
					if (Boolean.getBoolean("nls.verify.profileOnly")) { finish(client); return; }
					var server = client.getSingleplayerServer();
					var id = client.player.getUUID();
					server.execute(() -> {
						var player = server.getPlayerList().getPlayer(id);
						var serverLevel = player.level();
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
						marker.setCustomName(net.minecraft.network.chat.Component.literal("NlsImmersiveMarker"));
						serverLevel.addFreshEntity(marker);
						player.getInventory().setSelectedSlot(0);
						player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
						player.setHealth(13);
						markerApplied.set(true);
					});
					stage = Stage.SYNC;
				}
				case SYNC -> {
					if (!markerApplied.get() || client.player.getHealth() != 13 || client.player.getInventory().getItem(0).getCount() != 7) return;
					client.level.disconnect(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE);
					client.disconnect(new TitleScreen(), false);
					if (!Files.isRegularFile(Path.of("saves", folder, "level.dat"))) throw new AssertionError("World was not saved");
					stage = Stage.REOPEN;
				}
				case REOPEN -> {
					NoLoadingScreenConfig.get().immersiveMode = true;
					highestImmersiveOrder = 0;
					seenImmersiveStages.clear();
					stage = Stage.VERIFY_IMMERSIVE_SAVE;
					client.createWorldOpenFlows().openWorld(folder, () -> { throw new AssertionError("Reopen cancelled"); });
					observeImmersiveStage(client);
				}
				case VERIFY_IMMERSIVE_SAVE -> {
					if (client.player == null || client.level == null || PlaceholderWorld.active()
						|| ImmersiveLoading.active()
						|| !client.player.connection.hasClientLoaded() || client.player.tickCount < 30) return;
					if (highestImmersiveOrder < ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order()) {
						throw new AssertionError("Immersive reopen did not traverse through Stage 7: seen=" + seenImmersiveStages);
					}
					ItemStack saved = client.player.getInventory().getItem(0);
					if (!saved.is(Items.DIAMOND) || saved.getCount() != 7) {
						throw new AssertionError("Saved inventory mismatch: " + saved);
					}
					if (!client.level.getBlockState(anvilPos).is(Blocks.ANVIL)) {
						throw new AssertionError("Deferred solid AnvilBlock missing after Stage 7: " + client.level.getBlockState(anvilPos));
					}
					if (!client.level.getBlockState(grassPos).is(Blocks.SHORT_GRASS)) {
						throw new AssertionError("Deferred ShortGrass missing after Stage 7: " + client.level.getBlockState(grassPos));
					}
					if (!client.level.getBlockState(flowerPos).is(Blocks.POPPY)) {
						throw new AssertionError("Deferred Poppy missing after Stage 7: " + client.level.getBlockState(flowerPos));
					}
					boolean sawNamedEntity = false;
					for (var entity : client.level.entitiesForRendering()) {
						if (entity.getCustomName() != null && "NlsImmersiveMarker".equals(entity.getCustomName().getString())) {
							sawNamedEntity = true;
							break;
						}
					}
					if (!sawNamedEntity) {
						throw new AssertionError("Deferred entity custom-name metadata lost during immersive Stage 1-6 buffering");
					}
					NoLoadingScreenConfig.get().immersiveMode = false;
					NoLoadingScreen.LOGGER.info("FirstJoinGpu: real save + 7-stage immersive reopen PASSED; seenStages={} anvil/grass/poppy/entity verified", seenImmersiveStages);
					finish(client);
				}
				default -> throw new AssertionError(stage);
			}
		} finally { nested = false; }
	}

	private static void observeImmersiveStage(Minecraft client) {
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

	private static double percentile(double value) { return frames.get(Math.min(frames.size() - 1, (int) (frames.size() * value))); }

	private static void finish(Minecraft client) {
		stage = Stage.DONE;
		NoLoadingScreenConfig.get().immersiveMode = false;
		client.level.disconnect(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE);
		client.disconnect(new TitleScreen(), false);
		NoLoadingScreen.LOGGER.info("FirstJoinGpuVerification PASSED (isolated generated world only)");
		client.stop();
	}
}
