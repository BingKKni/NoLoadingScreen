package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/** Reuses vanilla mining against the disposable client scene and its offline connection. */
public final class PlaceholderMining {
	private PlaceholderMining() {}

	private static boolean allowed(final Minecraft client, final LocalPlayer player) {
		return PlaceholderWorld.owns(player) && !PlaceholderWorld.isPromotable()
			&& !player.isSpectator() && client.gameMode != null
			&& player.connection.getConnection() instanceof PlaceholderConnection;
	}

	private static @Nullable BlockHitResult target(final Minecraft client, final LocalPlayer player) {
		HitResult hit = player.pick(client.gameMode.getPickRange(), 1.0F, false);
		return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
			&& client.level.isLoaded(block.getBlockPos()) ? block : null;
	}

	public static void attack(final LocalPlayer player) {
		Minecraft client = Minecraft.getInstance();
		if (!allowed(client, player)) return;
		BlockHitResult hit = target(client, player);
		if (hit != null) client.gameMode.startDestroyBlock(hit.getBlockPos(), hit.getDirection());
	}

	public static void tick() {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (!allowed(client, player)) return;
		BlockHitResult hit = client.screen == null && client.getOverlay() == null && client.options.keyAttack.isDown()
			? target(client, player) : null;
		if (hit == null) {
			client.gameMode.stopDestroyBlock();
		} else if (client.gameMode.continueDestroyBlock(hit.getBlockPos(), hit.getDirection())) {
			client.particleEngine.crack(hit.getBlockPos(), hit.getDirection());
			PlayerAnimation.swingAttack(player);
		}
	}
}
