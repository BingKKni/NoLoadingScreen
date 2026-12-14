package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 满足条件时提前放行 WaitingForPlayerChunk 区块就绪门控。 */
@Mixin(targets = "net.minecraft.client.multiplayer.LevelLoadTracker$WaitingForPlayerChunk")
public abstract class WaitingForPlayerChunkMixin {
	// 单人或允许切服时提前返回就绪，跳过地形等待界面
	@Inject(method = "isReady", at = @At("HEAD"), cancellable = true)
	private void nls$releaseChunkReadiness(final CallbackInfoReturnable<Boolean> cir) {
		if (NoLoadingScreen.canReleaseTerrain()) {
			NoLoadingScreen.onGateReleased();
			cir.setReturnValue(true);
		}
	}
}
