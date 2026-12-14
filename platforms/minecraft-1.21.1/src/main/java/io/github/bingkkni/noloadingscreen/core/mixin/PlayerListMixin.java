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

/** 1.21.1 单人服务端构建登录包前同步预加载期间的提前移动与姿态。 */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	@Shadow
	@Final
	private MinecraftServer server;

	// 在创建服务端连接处理器前将客户端预载位姿写入 ServerPlayer
	@Inject(
		method = "placeNewPlayer(Lnet/minecraft/network/Connection;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/network/CommonListenerCookie;)V",
		at = @At(
			value = "NEW",
			target = "net/minecraft/server/network/ServerGamePacketListenerImpl"
		)
	)
	private void nls$applyPreloadMotionSync(
		final Connection connection,
		final ServerPlayer player,
		final CommonListenerCookie cookie,
		final CallbackInfo callbackInfo
	) {
		WorldPreload.applyServerSync(this.server, player);
	}
}
