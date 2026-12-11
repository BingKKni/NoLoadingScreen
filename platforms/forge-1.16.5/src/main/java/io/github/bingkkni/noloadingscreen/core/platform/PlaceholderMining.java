package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import javax.annotation.Nullable;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.BlockRayTraceResult;
import net.minecraft.util.math.RayTraceResult;

/** Runs native mining against the disposable save scene. */
public final class PlaceholderMining {
	private static final int BLOCK_BREAK_EVENT = 2001;

	private PlaceholderMining() {}

	private static boolean ownsOfflineController(final Minecraft client) {
		ClientPlayerEntity player = client.player;
		return SavingWorldView.retainingScene() && PlaceholderWorld.owns(player)
			&& client.gameMode != null && player.connection.getConnection() instanceof PlaceholderConnection;
	}

	@Nullable
	private static BlockRayTraceResult target(final Minecraft client) {
		if (client.player.isSpectator() || ClientUi.screen(client) != null || ClientUi.overlay(client) != null
			|| !client.isWindowActive() || !client.mouseHandler.isMouseGrabbed()) return null;
		RayTraceResult hit = client.player.pick(client.gameMode.getPickRange(), 1.0F, false);
		if (hit.getType() != RayTraceResult.Type.BLOCK) return null;
		BlockRayTraceResult block = (BlockRayTraceResult) hit;
		BlockPos pos = block.getBlockPos();
		return LevelAccess.hasChunk(client.level, pos.getX() >> 4, pos.getZ() >> 4) ? block : null;
	}

	public static void attack(final Minecraft client) {
		if (!ownsOfflineController(client)) return;
		mine(client, target(client), true);
	}

	public static void tick(final Minecraft client) {
		if (!ownsOfflineController(client)) return;
		mine(client, client.options.keyAttack.isDown() ? target(client) : null, false);
	}

	public static void stop(final Minecraft client) {
		if (ownsOfflineController(client)) client.gameMode.stopDestroyBlock();
	}

	private static void mine(final Minecraft client, @Nullable final BlockRayTraceResult hit, final boolean start) {
		if (hit == null) {
			client.gameMode.stopDestroyBlock();
			return;
		}
		BlockPos pos = hit.getBlockPos();
		BlockState before = client.level.getBlockState(pos);
		boolean accepted = start ? client.gameMode.startDestroyBlock(pos, hit.getDirection())
			: client.gameMode.continueDestroyBlock(pos, hit.getDirection());
		BlockState after = client.level.getBlockState(pos);
		if (before != after) {
			client.level.sendBlockUpdated(pos, before, after, 3);
			// With no server, play the break sound and debris locally.
			client.level.levelEvent(null, BLOCK_BREAK_EVENT, pos, Block.getId(before));
		} else if (accepted && !start && client.gameMode.isDestroying()) {
			client.particleEngine.addBlockHitEffects(pos, hit);
		}
		if (accepted && !start) client.player.swing(Hand.MAIN_HAND);
		if (!accepted) client.gameMode.stopDestroyBlock();
	}
}
