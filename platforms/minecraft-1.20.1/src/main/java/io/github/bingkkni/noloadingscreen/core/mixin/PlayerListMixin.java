package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies singleplayer preload position and stance overrides before login packets are built (1.18.2 - 1.20.1). */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	@Shadow
	@Final
	private MinecraftServer server;

	@Inject(
		method = "placeNewPlayer(Lnet/minecraft/network/Connection;Lnet/minecraft/server/level/ServerPlayer;)V",
		at = @At(
			value = "NEW",
			target = "net/minecraft/server/network/ServerGamePacketListenerImpl"
		)
	)
	private void nls$applyPreloadMotionSync(
		final Connection connection,
		final ServerPlayer player,
		final CallbackInfo callbackInfo
	) {
		WorldPreload.applyServerSync(this.server, player);
	}
}
