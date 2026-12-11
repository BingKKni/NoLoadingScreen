package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.play.ServerPlayNetHandler;
import net.minecraft.network.play.client.CConfirmTeleportPacket;
import net.minecraft.util.math.vector.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Advances the server player to the live preloaded position once the initial spawn teleport is accepted. */
@Mixin(ServerPlayNetHandler.class)
public abstract class ServerPlayNetHandlerMixin {
	@Shadow public ServerPlayerEntity player;
	@Shadow private Vector3d awaitingPositionFromClient;

	@Shadow
	public abstract void resetPosition();

	@Inject(method = "handleAcceptTeleportPacket", at = @At("RETURN"))
	private void nls$applyLiveAdvanceAfterAcceptTeleport(
		final CConfirmTeleportPacket packet, final CallbackInfo ci
	) {
		if (this.awaitingPositionFromClient == null && WorldPreload.consumePendingLiveAdvance(this.player)) {
			this.resetPosition();
		}
	}
}
