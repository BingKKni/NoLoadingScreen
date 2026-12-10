package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Applies immersive packet ordering to the contents of protocol bundles. */
@Mixin(ClientPacketListener.class)
public abstract class BundlePacketMixin {
	@WrapOperation(
		method = "handleBundlePacket",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"
		)
	)
	private void nls$interceptBundledPacket(
		final Packet<?> packet, final PacketListener listener, final Operation<Void> original
	) {
		if (!ImmersiveLoading.interceptClientboundPacket(packet, listener)) {
			original.call(packet, listener);
		}
	}
}
