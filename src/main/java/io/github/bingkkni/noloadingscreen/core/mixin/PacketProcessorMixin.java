package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import java.util.Queue;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** 为加载期数据包队列处理加上帧时间预算，避免长帧卡顿。 */
@Mixin(PacketProcessor.class)
public abstract class PacketProcessorMixin {
	@Unique private boolean nls$clientDrain;

	// 包裹主线程包队列排空并开启加载帧预算
	@WrapMethod(method = "processQueuedPackets")
	private void nls$loadingPacketBudget(final Operation<Void> original) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.packetProcessor() != (Object) this || !minecraft.isSameThread()
			|| this.nls$clientDrain || ReplayCompatibility.isReplayPlaybackActive()) {
			original.call();
			return;
		}
		this.nls$clientDrain = true;
		LoadingWork.PACKETS.begin();
		try {
			original.call();
		} finally {
			this.nls$clientDrain = false;
			LoadingWork.PACKETS.end();
		}
	}

	// 预算耗尽时提前结束本帧排空，让渲染线程及时出帧
	@WrapOperation(
		method = "processQueuedPackets",
		at = @At(value = "INVOKE", target = "Ljava/util/Queue;isEmpty()Z")
	)
	private boolean nls$yieldBetweenPackets(final Queue<?> queue, final Operation<Boolean> original) {
		if (original.call(queue)) return true;
		return this.nls$clientDrain && LoadingWork.PACKETS.exhausted();
	}
}
