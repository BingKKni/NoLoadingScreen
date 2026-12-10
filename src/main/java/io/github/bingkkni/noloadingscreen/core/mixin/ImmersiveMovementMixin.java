package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Includes vanilla teleport responses that send movement directly through the connection. */
@Mixin(Connection.class)
public abstract class ImmersiveMovementMixin {
	@Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
	private void nls$holdImmersiveMovement(final Packet<?> packet, final CallbackInfo ci) {
		if (ImmersiveLoading.blocksOutgoingPacket(packet)) ci.cancel();
	}
}
