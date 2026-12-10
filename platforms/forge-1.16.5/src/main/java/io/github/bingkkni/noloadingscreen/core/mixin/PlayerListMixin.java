package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.NetworkManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies singleplayer preload position and stance overrides before login packets are built (1.16.5). */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	@Shadow
	@Final
	private MinecraftServer server;

	@Inject(
		method = "placeNewPlayer(Lnet/minecraft/network/NetworkManager;Lnet/minecraft/entity/player/ServerPlayerEntity;)V",
		at = @At(
			value = "NEW",
			target = "net/minecraft/network/play/ServerPlayNetHandler"
		)
	)
	private void nls$applyPreloadMotionSync(
		final NetworkManager connection,
		final ServerPlayerEntity player,
		final CallbackInfo callbackInfo
	) {
		WorldPreload.applyServerSync(this.server, player);
	}
}
