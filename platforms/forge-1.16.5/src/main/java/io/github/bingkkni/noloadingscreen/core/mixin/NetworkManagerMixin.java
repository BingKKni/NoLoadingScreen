package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.GenericFutureListener;
import javax.annotation.Nullable;
import net.minecraft.network.IPacket;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Blocks premature movement packets during singleplayer immersive staging while preserving control packets. */
@Mixin(NetworkManager.class)
public abstract class NetworkManagerMixin {
	@Inject(
		method = "send(Lnet/minecraft/network/IPacket;Lio/netty/util/concurrent/GenericFutureListener;)V",
		at = @At("HEAD"),
		cancellable = true
	)
	private void nls$blockPrematureImmersiveMovement(
		final IPacket<?> packet,
		@Nullable final GenericFutureListener<? extends Future<? super Void>> listener,
		final CallbackInfo ci
	) {
		if (ImmersiveLoading.blocksOutgoingPacket(packet)) {
			ci.cancel();
		}
	}
}
