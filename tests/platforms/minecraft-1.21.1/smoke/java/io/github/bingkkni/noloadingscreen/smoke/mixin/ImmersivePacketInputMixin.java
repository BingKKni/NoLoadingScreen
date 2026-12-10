package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.smoke.ImmersivePacketGpuVerification;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observes input generations without treating terrain replay as a new server update. */
@Mixin(value = ImmersiveLoading.class, remap = false)
public abstract class ImmersivePacketInputMixin {
	@Shadow private static boolean replayingPackets;

	@Inject(method = "interceptClientboundPacket", at = @At("HEAD"), remap = false)
	private static void nls$observePacketInput(
		final Packet<?> packet, final PacketListener listener, final CallbackInfoReturnable<Boolean> cir
	) {
		if (!replayingPackets) ImmersivePacketGpuVerification.recordIncoming(packet);
	}
}
