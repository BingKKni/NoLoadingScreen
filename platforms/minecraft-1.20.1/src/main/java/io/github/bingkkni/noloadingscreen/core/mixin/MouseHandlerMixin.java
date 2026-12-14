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

/** 协调鼠标事件在占位世界绑定与同步等待循环中的派发。 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Shadow @Final private Minecraft minecraft;
	@Shadow private double accumulatedDX;
	@Shadow private double accumulatedDY;

	// 无玩家时清空累计鼠标位移并跳过 turnPlayer
	@Inject(method = "turnPlayer()V", at = @At("HEAD"), cancellable = true)
	private void nls$discardPlayerlessTurn(final CallbackInfo ci) {
		if (this.minecraft.player == null) {
			this.accumulatedDX = 0.0;
			this.accumulatedDY = 0.0;
			ci.cancel();
		}
	}
	// 同步等待循环中立即派发鼠标输入，其余场景沿用原调度
	@WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"), require = 4)
	private void nls$dispatchWaitingMouse(final Minecraft minecraft, final Runnable input, final Operation<Void> original) {
		LoadingWaitLoop.dispatchInput(minecraft, input, original);
	}

	// 鼠标按键回调期间临时绑定占位世界（真实世界加入前也会访问玩家）
	@WrapMethod(method = "onPress")
	private void nls$bindPlaceholderButton(final long window, final int button, final int action, final int modifiers, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(window, button, action, modifiers);
		} finally {
			// 恢复绑定前的世界上下文
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 鼠标滚轮与移动回调期间临时绑定占位世界
	@WrapMethod(method = {"onScroll(JDD)V", "onMove(JDD)V"})
	private void nls$bindPlaceholderMouse(final long window, final double x, final double y, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(window, x, y);
		} finally {
			// 恢复绑定前的世界上下文
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
