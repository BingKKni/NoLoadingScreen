package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 统计主线程单个客户端入站数据包的耗时供帧预算决策。 */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
public abstract class PacketDispatchMixin {
	// 记录单个入站数据包在主线程的处理时长
	@WrapOperation(
		method = "handle",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"
		)
	)
	private void nls$measureIndividualPacket(
		final Packet<?> packet, final PacketListener listener, final Operation<Void> original
	) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean clientboundOnMain = listener.flow() == PacketFlow.CLIENTBOUND
			&& minecraft != null
			&& minecraft.isSameThread();
		long start = clientboundOnMain ? LoadingWork.startTiming() : 0L;
		try {
			original.call(packet, listener);
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.PACKET, start, packet.getClass());
		}
	}
}
