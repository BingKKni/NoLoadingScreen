package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 将 LevelLoadTracker 生命周期事件桥接到核心加载状态机。 */
@Mixin(LevelLoadTracker.class)
public abstract class LevelLoadTrackerMixin {
	// 通知客户端世界加载启动
	@Inject(method = "startClientLoad", at = @At("RETURN"))
	private void nls$onLoadStart(final LocalPlayer player, final ClientLevel level, final net.minecraft.client.renderer.LevelRenderer renderer, final CallbackInfo ci) {
		NoLoadingScreen.onLoadStart((LevelLoadTracker) (Object) this);
	}

	// 通知首批加载数据包已到达
	@Inject(method = "loadingPacketsReceived", at = @At("HEAD"))
	private void nls$onLoadingPacketsReceived(final CallbackInfo ci) {
		NoLoadingScreen.onLoadingPacketsReceived();
	}

	// 每帧/每刻同步加载跟踪器状态
	@Inject(method = "tickClientLoad", at = @At("HEAD"))
	private void nls$onTick(final CallbackInfo ci) {
		NoLoadingScreen.onTrackerTick((LevelLoadTracker) (Object) this);
	}

	// 世界就绪判定返回真时触发就绪回调
	@Inject(method = "isLevelReady", at = @At("RETURN"))
	private void nls$onLevelReady(final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			NoLoadingScreen.onLevelReady();
		}
	}
}
