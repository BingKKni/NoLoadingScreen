package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import net.minecraft.client.Minecraft;
import net.minecraft.network.INetHandler;
import net.minecraft.network.IPacket;
import net.minecraft.network.PacketThreadUtil;
import net.minecraft.network.ThreadQuickExitException;
import net.minecraft.util.concurrent.ThreadTaskExecutor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Schedules clientbound packets with per-packet timing and 7-stage immersive packet interception (1.16.5). */
@Mixin(PacketThreadUtil.class)
public abstract class PacketThreadUtilMixin {
	@Inject(
		method = "ensureRunningOnSameThread(Lnet/minecraft/network/IPacket;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/concurrent/ThreadTaskExecutor;)V",
		at = @At("HEAD"),
		cancellable = true
	)
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static <T extends INetHandler> void nls$scheduleClientboundPacket(
		final IPacket<T> packet,
		final T listener,
		final ThreadTaskExecutor<?> executor,
		final CallbackInfo ci
	) {
		if (!executor.isSameThread() && executor == Minecraft.getInstance()) {
			executor.execute(new Runnable() {
				@Override
				public void run() {
					if (!listener.getConnection().isConnected()) return;
					long start = LoadingWork.startTiming();
					try {
						if (ImmersiveLoading.interceptClientboundPacket(packet, listener)) {
							return;
						}
						((IPacket) packet).handle(listener);
					} finally {
						LoadingWork.endTiming(LoadingWork.Stage.PACKET, start, packet.getClass());
					}
				}
			});
			throw ThreadQuickExitException.RUNNING_ON_DIFFERENT_THREAD;
		}
	}
}
