package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.1 鼠标回调期间绑定占位世界并转发等待循环鼠标事件。 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Shadow @Final private Minecraft minecraft;

	// 无玩家实例时跳过视角旋转
	@Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
	private void nls$skipTurnWithoutPlayer(final double elapsed, final CallbackInfo ci) {
		if (this.minecraft.player == null) ci.cancel();
	}
	// 等待循环中将鼠标输入回调分发到加载等待队列
	@WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"), require = 4)
	private void nls$dispatchWaitingMouse(final Minecraft minecraft, final Runnable input, final Operation<Void> original) {
		LoadingWaitLoop.dispatchInput(minecraft, input, original);
	}

	// 按键回调临时绑定占位世界（1.21.1 onPress 会检查 minecraft.player）
	@WrapMethod(method = "onPress")
	private void nls$bindPlaceholderButton(final long window, final int button, final int action, final int modifiers, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(window, button, action, modifiers);
		} finally {
			// 恢复真实世界字段
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 滚轮回调临时绑定占位世界以切换快捷栏
	@WrapMethod(method = "onScroll")
	private void nls$bindPlaceholderMouse(final long handle, final double x, final double y, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(handle, x, y);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
