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

/** 监听客户端加载追踪器生命周期，驱动加载门控与放行。 */
@Mixin(LevelLoadTracker.class)
public abstract class LevelLoadTrackerMixin {
	// 记录客户端进入世界加载阶段
	@Inject(method = "startClientLoad", at = @At("RETURN"))
	private void nls$onLoadStart(final LocalPlayer player, final ClientLevel level, final CallbackInfo ci) {
		NoLoadingScreen.onLoadStart((LevelLoadTracker) (Object) this);
	}

	// 标记首批世界数据包已到达
	@Inject(method = "loadingPacketsReceived", at = @At("HEAD"))
	private void nls$onLoadingPacketsReceived(final CallbackInfo ci) {
		NoLoadingScreen.onLoadingPacketsReceived();
	}

	// 每刻同步追踪器进度并评估提前放行条件
	@Inject(method = "tickClientLoad", at = @At("HEAD"))
	private void nls$onTick(final CallbackInfo ci) {
		NoLoadingScreen.onTrackerTick((LevelLoadTracker) (Object) this);
	}

	// 世界就绪时结束加载态
	@Inject(method = "isLevelReady", at = @At("RETURN"), cancellable = true)
	private void nls$onLevelReady(final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			NoLoadingScreen.onLevelReady();
		}
	}
}
