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

/** 占位阶段屏蔽 F3 调试组合键，并在同步等待循环中直通键盘输入。 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
	// 占位世界激活时吞掉 F3 调试快捷键
	@Inject(method = "handleDebugKeys", at = @At("HEAD"), cancellable = true)
	private void nls$blockLoadingDebugActions(final int key, final CallbackInfoReturnable<Boolean> cir) {
		if (PlaceholderWorld.active()) cir.setReturnValue(Boolean.TRUE);
	}

	// 同步等待循环中立即派发键盘回调，避免输入堆积
	@WrapOperation(
		method = "*",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"),
		require = 3
	)
	private void nls$dispatchWaitingKey(final Minecraft minecraft, final Runnable input, final Operation<Void> original) {
		LoadingWaitLoop.dispatchInput(minecraft, input, original);
	}
}
