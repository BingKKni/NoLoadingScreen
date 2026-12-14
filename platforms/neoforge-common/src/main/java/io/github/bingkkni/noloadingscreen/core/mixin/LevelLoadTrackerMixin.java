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

/** LevelLoadTracker 生命周期回调挂钩。 */
@Mixin(LevelLoadTracker.class)
public abstract class LevelLoadTrackerMixin {
	// 通知客户端世界加载开始
	@Inject(method = "startClientLoad", at = @At("RETURN"))
	private void nls$onLoadStart(final LocalPlayer player, final ClientLevel level, final net.minecraft.client.renderer.LevelRenderer renderer, final CallbackInfo ci) {
		NoLoadingScreen.onLoadStart((LevelLoadTracker) (Object) this);
	}

	// 记录服务端已下发初始加载数据包
	@Inject(method = "loadingPacketsReceived", at = @At("HEAD"))
	private void nls$onLoadingPacketsReceived(final CallbackInfo ci) {
		NoLoadingScreen.onLoadingPacketsReceived();
	}

	// 同步加载追踪器每 tick 状态
	@Inject(method = "tickClientLoad", at = @At("HEAD"))
	private void nls$onTick(final CallbackInfo ci) {
		NoLoadingScreen.onTrackerTick((LevelLoadTracker) (Object) this);
	}

	// 世界就绪返回 true 时触发就绪通知
	@Inject(method = "isLevelReady", at = @At("RETURN"), cancellable = true)
	private void nls$onLevelReady(final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			NoLoadingScreen.onLevelReady();
		}
	}
}
