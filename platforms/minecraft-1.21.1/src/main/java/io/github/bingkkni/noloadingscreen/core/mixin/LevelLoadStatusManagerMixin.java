package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.1 通过 LevelLoadStatusManager 追踪加载周期并放行区块就绪门控。 */
@Mixin(LevelLoadStatusManager.class)
public abstract class LevelLoadStatusManagerMixin {
	// 状态管理器构造完成时记录客户端加载开始
	@Inject(method = "<init>", at = @At("RETURN"))
	private void nls$onLoadStart(
		final LocalPlayer player,
		final ClientLevel level,
		final LevelRenderer renderer,
		final CallbackInfo ci
	) {
		NoLoadingScreen.onLoadStart((LevelLoadStatusManager) (Object) this);
	}

	// 记录服务端已下发初始加载数据包
	@Inject(method = "loadingPacketsReceived", at = @At("HEAD"))
	private void nls$onLoadingPacketsReceived(final CallbackInfo ci) {
		NoLoadingScreen.onLoadingPacketsReceived();
	}

	// 同步加载状态管理器每 tick 推进
	@Inject(method = "tick", at = @At("HEAD"))
	private void nls$onTick(final CallbackInfo ci) {
		NoLoadingScreen.onStatusManagerTick((LevelLoadStatusManager) (Object) this);
	}

	// 满足放行条件时绕过区块网格编译检查，提前就绪
	@WrapOperation(
		method = "tick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiled(Lnet/minecraft/core/BlockPos;)Z"
		)
	)
	private boolean nls$releaseChunkReadiness(
		final LevelRenderer renderer, final BlockPos pos, final Operation<Boolean> original
	) {
		if (NoLoadingScreen.canReleaseTerrain()) {
			NoLoadingScreen.onGateReleased();
			return true;
		}
		return original.call(renderer, pos);
	}

	// tick 后世界就绪且退出占位时触发就绪回调
	@Inject(method = "tick", at = @At("RETURN"))
	private void nls$notifyReadyAfterTick(final CallbackInfo ci) {
		if (!PlaceholderWorld.active() && ((LevelLoadStatusManager) (Object) this).levelReady()) {
			NoLoadingScreen.onLevelReady();
		}
	}
}
