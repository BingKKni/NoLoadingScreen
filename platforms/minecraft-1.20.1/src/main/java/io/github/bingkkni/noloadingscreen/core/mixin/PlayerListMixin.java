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

/** 集成服务端构造登录包前应用单人预载位移与朝向同步（1.18.2–1.20.1）。 */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	@Shadow
	@Final
	private MinecraftServer server;

	// 在创建 ServerGamePacketListenerImpl 前将预载运动快照写入 ServerPlayer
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
