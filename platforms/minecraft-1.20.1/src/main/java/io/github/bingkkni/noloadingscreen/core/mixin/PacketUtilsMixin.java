package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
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

/** Tags queued clientbound packet tasks for frame budgeting and routes immersive stage packet interception (1.18.2 - 1.20.1). */
@Mixin(PacketUtils.class)
public abstract class PacketUtilsMixin {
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
			if (clientboundOnMain && ImmersiveLoading.interceptClientboundPacket(packet, listener)) {
				return;
			}
			original.call(packet, listener);
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.PACKET, start, packet.getClass());
		}
	}
}
