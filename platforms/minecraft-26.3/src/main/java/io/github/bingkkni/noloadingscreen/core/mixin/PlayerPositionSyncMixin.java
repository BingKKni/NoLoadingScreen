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

/** Keeps preloaded handoff inside vanilla's one-position-per-client-tick cadence. */
@Mixin(LocalPlayer.class)
public abstract class PlayerPositionSyncMixin implements PlayerPositionSync {
	@Unique private boolean nls$positionSyncRequested;

	@Override
	public void nls$requestPositionSync() {
		this.nls$positionSyncRequested = true;
	}

	@ModifyVariable(method = "sendPosition", at = @At("STORE"), ordinal = 0)
	private boolean nls$includePosition(final boolean changed) {
		return changed || this.nls$positionSyncRequested;
	}

	@ModifyVariable(method = "sendPosition", at = @At("STORE"), ordinal = 1)
	private boolean nls$includeRotation(final boolean changed) {
		return changed || this.nls$positionSyncRequested;
	}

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
