package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.platform.PlayerPositionSync;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 26.3 预加载交接位置同步，沿用原版每 tick 一次移动包节奏。 */
@Mixin(LocalPlayer.class)
public abstract class PlayerPositionSyncMixin implements PlayerPositionSync {
	@Unique private boolean nls$positionSyncRequested;

	// 标记下一次 sendPosition 强制同步位置与朝向
	@Override
	public void nls$requestPositionSync() {
		this.nls$positionSyncRequested = true;
	}

	// 同步请求待处理时强制视为位置已变化
	@ModifyVariable(method = "sendPosition", at = @At("STORE"), ordinal = 0)
	private boolean nls$includePosition(final boolean changed) {
		return changed || this.nls$positionSyncRequested;
	}

	// 同步请求待处理时强制视为朝向已变化
	@ModifyVariable(method = "sendPosition", at = @At("STORE"), ordinal = 1)
	private boolean nls$includeRotation(final boolean changed) {
		return changed || this.nls$positionSyncRequested;
	}

	// 发出 PosRot 移动包后清除待同步标记
	@WrapOperation(
		method = "sendPosition",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V")
	)
	private void nls$completePositionSync(
		final ClientPacketListener listener, final Packet<?> packet, final Operation<Void> original
	) {
		original.call(listener, packet);
		if (packet instanceof ServerboundMovePlayerPacket.PosRot) {
			this.nls$positionSyncRequested = false;
		}
	}
}
