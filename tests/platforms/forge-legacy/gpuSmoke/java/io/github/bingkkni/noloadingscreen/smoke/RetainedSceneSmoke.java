package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderInteraction;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.PlaceholderMining;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Shared offline interaction checks for retained legacy client scenes. */
public final class RetainedSceneSmoke {
	private RetainedSceneSmoke() {}

	public static BlockPos prepareOffOriginPlayer(final ServerLevel level, final ServerPlayer player) {
		level.getChunk(32, -32);
		int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 512, -512);
		player.teleportTo(512.5, height, -511.5);
		BlockPos base = player.blockPosition();
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				BlockPos floor = base.offset(x, -1, z);
				level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
				for (int y = 1; y <= 4; y++) {
					level.setBlockAndUpdate(floor.above(y), Blocks.AIR.defaultBlockState());
				}
			}
		}
		return base;
	}

	public static boolean verifySavingInteraction(final Minecraft client, final BlockPos anvilPos) {
		if (anvilPos == null || !PlaceholderWorld.bind()) return false;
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
			NoLoadingScreen.LOGGER.info("[world-gpu] Saving scene creative mining, survival mining, and placement passed");
			return true;
		} finally {
			PlaceholderWorld.unbind();
		}
	}
}
