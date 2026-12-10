package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Syncs the preloaded player's motion, pose, and look direction onto the IntegratedServer player before login packets flush. */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	@Shadow @Final private MinecraftServer server;

	@Inject(
		method = "placeNewPlayer",
		at = @At(
			value = "NEW",
			target = "net/minecraft/server/network/ServerGamePacketListenerImpl"
		)
	)
	private void nls$syncPreloadMotion(
		final Connection connection, final ServerPlayer player, final CommonListenerCookie cookie, final CallbackInfo ci
	) {
		WorldPreload.applyServerSync(this.server, player);
	}
}
