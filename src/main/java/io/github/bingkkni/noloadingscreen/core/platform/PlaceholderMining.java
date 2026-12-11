package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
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
		HitResult hit = player.pick(MiningAccess.reach(client, player), 1.0F, false);
		return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
			&& client.level.isLoaded(block.getBlockPos()) ? block : null;
	}

	public static void attack(final LocalPlayer player) {
		Minecraft client = Minecraft.getInstance();
		ClientDiagnostics.count("attacks");
		if (!allowed(client, player)) {
			if (ClientDiagnostics.first("attack.reject")) {
				ClientDiagnostics.event("attack.reject", "owns=" + PlaceholderWorld.owns(player)
					+ " promotable=" + PlaceholderWorld.isPromotable()
					+ " spectator=" + player.isSpectator()
					+ " modePresent=" + (client.gameMode != null)
					+ " offline=" + (player.connection.getConnection() instanceof PlaceholderConnection));
			}
			return;
		}
		BlockHitResult hit = target(client, player);
		if (ClientDiagnostics.first("attack.target")) {
			ClientDiagnostics.event("attack.target", "target=" + (hit == null ? "miss" : hit.getBlockPos())
				+ " mode=" + client.gameMode.getPlayerMode() + " reach=" + MiningAccess.reach(client, player));
		}
		if (hit != null) mine(client, () -> client.gameMode.startDestroyBlock(hit.getBlockPos(), hit.getDirection()));
	}

	private static void mine(final Minecraft client, final Runnable action) {
		PlaceholderBlockEffects.runLocal(client.level, action);
	}

	public static void tick() {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (!allowed(client, player)) return;
		BlockHitResult hit = ClientUi.screen(client) == null && ClientUi.overlay(client) == null && client.options.keyAttack.isDown()
			? target(client, player) : null;
		if (hit == null) {
			client.gameMode.stopDestroyBlock();
		} else {
			ClientDiagnostics.count("heldMiningTicks");
			mine(client, () -> {
				boolean continued = client.gameMode.continueDestroyBlock(hit.getBlockPos(), hit.getDirection());
				if (continued) {
					MiningAccess.crack(client, hit);
					PlayerAnimation.swingAttack(player);
				}
			});
		}
	}
}
