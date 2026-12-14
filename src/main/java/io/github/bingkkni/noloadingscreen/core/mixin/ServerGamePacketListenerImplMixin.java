package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 客户端确认初始传送后，将集成服务端玩家推进至实时预加载坐标。 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {
	@Shadow public ServerPlayer player;
	@Shadow private Vec3 awaitingPositionFromClient;

	@Shadow
	public abstract void resetPosition();

	// 初始传送确认完成后应用待推进的预加载坐标
	@Inject(method = "handleAcceptTeleportPacket", at = @At("RETURN"))
	private void nls$applyLiveAdvanceAfterAcceptTeleport(
		final ServerboundAcceptTeleportationPacket packet, final CallbackInfo ci
	) {
		if (this.awaitingPositionFromClient == null && WorldPreload.consumePendingLiveAdvance(this.player)) {
			this.resetPosition();
		}
	}
}
