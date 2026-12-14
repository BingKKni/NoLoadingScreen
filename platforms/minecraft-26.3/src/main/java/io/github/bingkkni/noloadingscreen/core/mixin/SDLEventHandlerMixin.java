package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.SDLEventHandler;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 26.3 SDL 事件泵调度适配，使等待帧内联执行全部 8 类输入回调。 */
@Mixin(SDLEventHandler.class)
public abstract class SDLEventHandlerMixin {
	// 包装全部 8 处输入投递点，等待帧内直接调度并保留常态可串联性
	@WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"), require = 8)
	private void nls$dispatchWaitingInput(final Minecraft minecraft, final Runnable input, final Operation<Void> original) {
		LoadingWaitLoop.dispatchInput(minecraft, input, original);
	}
}
