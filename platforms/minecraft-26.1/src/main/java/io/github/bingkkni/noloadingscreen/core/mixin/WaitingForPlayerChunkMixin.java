package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 允许单人或符合条件的跨服切图提前放行玩家区块就绪闸门。 */
@Mixin(targets = "net.minecraft.client.multiplayer.LevelLoadTracker$WaitingForPlayerChunk")
public abstract class WaitingForPlayerChunkMixin {
	// 满足地形放行条件时提前返回就绪并通知核心状态机
	@Inject(method = "isReady", at = @At("HEAD"), cancellable = true)
	private void nls$releaseChunkReadiness(final CallbackInfoReturnable<Boolean> cir) {
		if (NoLoadingScreen.canReleaseTerrain()) {
			NoLoadingScreen.onGateReleased();
			cir.setReturnValue(true);
		}
	}
}
