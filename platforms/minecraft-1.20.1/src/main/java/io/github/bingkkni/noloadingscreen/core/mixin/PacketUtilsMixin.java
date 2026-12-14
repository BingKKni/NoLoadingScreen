package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.PacketTasks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 标记客户端数据包队列任务以参与分帧预算并统计处理耗时（1.18.2–1.20.1）。 */
@Mixin(PacketUtils.class)
public abstract class PacketUtilsMixin {
	// 入队客户端主线程前为数据包任务打上预算标记
	@WrapOperation(
		method = "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/util/thread/BlockableEventLoop;executeIfPossible(Ljava/lang/Runnable;)V"
		)
	)
	private static void nls$tagClientPacketTask(
		final BlockableEventLoop<?> executor, final Runnable task, final Operation<Void> original
	) {
		Runnable wrapped = executor == Minecraft.getInstance() ? PacketTasks.wrap(task) : task;
		original.call(executor, wrapped);
	}

	// 统计主线程客户端游玩数据包的处理耗时
	@WrapOperation(
		method = "*",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"
		)
	)
	private static void nls$interceptAndMeasureClientPacket(
		final Packet<?> packet, final PacketListener listener, final Operation<Void> original
	) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean clientboundOnMain = listener instanceof ClientGamePacketListener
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
