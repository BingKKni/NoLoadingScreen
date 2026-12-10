package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.PacketUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Intercepts and measures clientbound packets queued through 1.21.1 PacketUtils onto the client thread. */
@Mixin(PacketUtils.class)
public abstract class PacketDispatchMixin {
	@WrapOperation(
		method = "*",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"
		)
	)
	private static void nls$measureIndividualPacket(
		final Packet<?> packet, final PacketListener listener, final Operation<Void> original
	) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean clientboundOnMain = listener.flow() == PacketFlow.CLIENTBOUND
			&& minecraft != null
			&& minecraft.isSameThread();
		long start = clientboundOnMain ? LoadingWork.startTiming() : 0L;
		try {
			if (clientboundOnMain && ImmersiveLoading.interceptClientboundPacket(packet, listener)) {
				return;
			}
			original.call(packet, listener);
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.PACKET, start, packet.getClass());
		}
	}
}
