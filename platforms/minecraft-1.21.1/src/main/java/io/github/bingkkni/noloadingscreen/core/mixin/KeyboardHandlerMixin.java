package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.21.1 占位阶段屏蔽 F3 调试键并转发等待循环键盘事件。 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
	// 占位世界活跃时拦截 F3 调试组合键
	@Inject(method = "handleDebugKeys", at = @At("HEAD"), cancellable = true)
	private void nls$blockLoadingDebugActions(final int key, final CallbackInfoReturnable<Boolean> cir) {
		if (PlaceholderWorld.active()) cir.setReturnValue(true);
	}

	// 等待循环中将键盘输入回调分发到加载等待队列
	@WrapOperation(
		method = "*",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"),
		require = 3
	)
	private void nls$dispatchWaitingKey(
		final Minecraft minecraft, final Runnable input, final Operation<Void> original
	) {
		LoadingWaitLoop.dispatchInput(minecraft, input, original);
	}
}
