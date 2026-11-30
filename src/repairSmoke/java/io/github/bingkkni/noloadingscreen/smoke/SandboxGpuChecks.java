package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;
import io.github.bingkkni.noloadingscreen.core.CapeContinuity;
import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderEquipment;
import io.github.bingkkni.noloadingscreen.core.PlaceholderInteraction;
import io.github.bingkkni.noloadingscreen.core.PlaceholderItems;
import io.github.bingkkni.noloadingscreen.core.PlaceholderVisuals;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import io.github.bingkkni.noloadingscreen.core.platform.SceneFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Real players, registries, equipment, entities and optional cape physics in an isolated client. */
public final class SandboxGpuChecks {
	private static int checks;
	private SandboxGpuChecks() {}

	public static void run(Minecraft client) throws Exception {
		check(PlaceholderWorld.bind(), "Bind sandbox checks");
		try {
			LocalPlayer player = client.player;
			var initialize = PlaceholderWorld.class.getDeclaredMethod("initializeMovement");
			initialize.setAccessible(true);
			for (GameType mode : GameType.values()) {
				client.gameMode.setLocalMode(mode);
				player.getAbilities().mayfly = player.getAbilities().flying = false;
				initialize.invoke(null);
				PlaceholderWorld.tick();
				check(player.gameMode() == mode && !player.getAbilities().flying, "Mode and server flight denial retained: " + mode);
				check(player.noPhysics == (mode == GameType.SPECTATOR), "Only spectator noclip is implicit: " + mode);
			}
			client.gameMode.setLocalMode(GameType.CREATIVE);
			player.getAbilities().instabuild = true;
			player.getAbilities().mayBuild = true;
			initialize.invoke(null);
			BlockPos pos = new BlockPos(8, 79, 10);
			var stone = Blocks.STONE.defaultBlockState();
			client.level.setBlock(pos, stone, 3);
			player.getInventory().setSelectedSlot(0);
			player.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 3));
			BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, .5, 0), Direction.UP, pos, false);
			check(PlaceholderInteraction.placeBlock(player, InteractionHand.MAIN_HAND, hit) && player.getMainHandItem().getCount() == 3,
				"Creative placement does not consume the stack");

			client.gameMode.setLocalMode(GameType.SURVIVAL);
			player.getAbilities().instabuild = false;
			initialize.invoke(null);
			player.getInventory().clearContent();
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
			PlaceholderEquipment.update(player);
			PlaceholderItems.dropSelected(player, false);
			check(player.getMainHandItem().getCount() == 2, "Drop removes one real stack item");
			ItemEntity drop = client.level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3)).stream()
				.filter(PlaceholderItems::owns).findFirst().orElseThrow();
			for (int i = 0; i < 39; i++) { drop.setPos(player.position()); drop.setDeltaMovement(Vec3.ZERO); PlaceholderItems.tick(player); }
			check(!drop.isRemoved() && player.getMainHandItem().getCount() == 2, "Pickup delay prevents immediate re-collection");
			drop.setPos(player.position()); PlaceholderItems.tick(player);
			check(drop.isRemoved() && player.getMainHandItem().getCount() == 3, "Dropped components/stack are picked up locally");
			check(player.getMainHandItem().getPopTime() == 5, "Pickup starts the vanilla hotbar pop animation");
			for (int time = 4; time >= 0; time--) {
				PlaceholderItems.tick(player);
				check(player.getMainHandItem().getPopTime() == time, "Hotbar pop advances once per local tick: " + time);
			}

			for (int i = 0; i < 20; i++) {
				player.setOldPosAndRot();
				player.setPos(player.position().add(0, 0, .2));
				PlaceholderVisuals.tick(player, new Vec3(0, 0, .2));
			}
			var cape = ((CapeState) player.avatarState()).nls$capture(player.position());
			Object simulation = WaveyCapesCompatibility.capture(player);
			CapeContinuity.capture(player);
			LocalPlayer incoming = SceneFactory.createPlayer(client.gameMode, client.level);
			incoming.setPos(4000, 80, 4000);
			incoming.yBodyRot = player.yBodyRot;
			CapeContinuity.restore(incoming, true);
			var restored = ((CapeState) incoming.avatarState()).nls$capture(incoming.position());
			check(restored.current().distanceTo(cape.current()) < 1e-6 && restored.previous().distanceTo(cape.previous()) < 1e-6, "Login keeps both relative cape positions");
			if (simulation != null && LoaderServices.isModLoaded(WaveyCapesCompatibility.MOD_ID)) {
				check(WaveyCapesCompatibility.capture(incoming) == simulation, "Login keeps the exact WaveyCapes physics simulation");
			}
			EntityCullingCompatibility.prepareEntity(player);
			player.setPos(8.5, 78, 8.5);
			player.setDeltaMovement(Vec3.ZERO);
			client.gameMode.setLocalMode(GameType.CREATIVE);
			player.getAbilities().instabuild = true;
			initialize.invoke(null);
			player.getInventory().clearContent();
			NoLoadingScreen.LOGGER.info("SandboxGpuChecks PASSED: {} assertions.", checks);
		} finally { PlaceholderWorld.unbind(); }
	}

	private static void check(boolean condition, String message) { checks++; if (!condition) throw new AssertionError(message); }
}
