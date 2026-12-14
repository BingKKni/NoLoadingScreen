package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 同步等待期接管鼠标事件、占位按钮/滚轮绑定与诊断采样。 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Shadow @Final private Minecraft minecraft;
	@Shadow private boolean ignoreFirstMove;
	@Shadow private double xpos;
	@Shadow private double accumulatedDX;
	@Shadow private boolean mouseGrabbed;

	@Unique private long nls$probeWindowStartMs;
	@Unique private long nls$postLoadUntilMs;
	@Unique private int nls$probeMoves;
	@Unique private int nls$probeIgnoreDrops;
	@Unique private int nls$probeInactiveDrops;
	@Unique private double nls$probeRawAbsDx;
	@Unique private int nls$probePolls;
	@Unique private int nls$probeTurns;
	@Unique private int nls$probeNullPlayerDrops;
	@Unique private double nls$probeTurnedAbsDx;

	// 用可串联 WrapOperation 接管同步等待期鼠标回调，避免与其他输入钩子冲突
	@WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"), require = 4)
	private void nls$dispatchWaitingMouse(final Minecraft minecraft, final Runnable input, final Operation<Void> original) {
		LoadingWaitLoop.dispatchInput(minecraft, input, original);
	}

	// 鼠标按键前临时绑定占位世界并在 finally 恢复
	@WrapMethod(method = "onButton")
	private void nls$bindPlaceholderButton(final long handle, final MouseButtonInfo buttonInfo, final int action, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(handle, buttonInfo, action);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 鼠标滚轮前临时绑定占位世界并在 finally 恢复
	@WrapMethod(method = "onScroll")
	private void nls$bindPlaceholderMouse(final long handle, final double x, final double y, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(handle, x, y);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 诊断模式下统计加载期鼠标移动采样
	@Inject(method = "onMove", at = @At("HEAD"))
	private void nls$probeMove(final long handle, final double x, final double y, final CallbackInfo ci) {
		if (!ClientDiagnostics.ENABLED || handle != this.minecraft.getWindow().handle()) return;
		if (NoLoadingScreen.isLoading()) {
			this.nls$postLoadUntilMs = System.currentTimeMillis() + 2000L;
		} else if (System.currentTimeMillis() > this.nls$postLoadUntilMs) {
			return;
		}
		this.nls$probeMoves++;
		if (this.ignoreFirstMove) {
			this.nls$probeIgnoreDrops++;
		} else if (!this.minecraft.isWindowActive()) {
			this.nls$probeInactiveDrops++;
		} else {
			this.nls$probeRawAbsDx += Math.abs(x - this.xpos);
		}
	}

	// 诊断模式下按秒汇总鼠标转向率与丢弃统计
	@Inject(method = "handleAccumulatedMovement", at = @At("HEAD"))
	private void nls$probeAccumulatedMovement(final CallbackInfo ci) {
		if (!ClientDiagnostics.ENABLED) return;
		long now = System.currentTimeMillis();
		boolean loading = NoLoadingScreen.isLoading();
		if (loading) {
			this.nls$postLoadUntilMs = now + 2000L;
		} else if (now > this.nls$postLoadUntilMs) {
			this.nls$probeWindowStartMs = 0L;
			return;
		}
		this.nls$probePolls++;
		if (this.minecraft.isWindowActive() && this.mouseGrabbed) {
			if (this.minecraft.player != null) {
				this.nls$probeTurns++;
				this.nls$probeTurnedAbsDx += Math.abs(this.accumulatedDX);
			} else if (this.accumulatedDX != 0.0) {
				this.nls$probeNullPlayerDrops++;
			}
		}
		if (this.nls$probeWindowStartMs == 0L) {
			this.nls$probeWindowStartMs = now;
		} else if (now - this.nls$probeWindowStartMs >= 1000L) {
			long handle = this.minecraft.getWindow().handle();
			int rawMode = GLFW.glfwGetInputMode(handle, GLFW.GLFW_RAW_MOUSE_MOTION);
			int cursorMode = GLFW.glfwGetInputMode(handle, GLFW.GLFW_CURSOR);
			ClientDiagnostics.event(
				"mouse.rate",
				"loading=" + loading
					+ " moves=" + this.nls$probeMoves
					+ " ignoreDrops=" + this.nls$probeIgnoreDrops
					+ " inactiveDrops=" + this.nls$probeInactiveDrops
					+ " rawDX=" + Math.round(this.nls$probeRawAbsDx)
					+ " polls=" + this.nls$probePolls
					+ " turns=" + this.nls$probeTurns
					+ " nullDrops=" + this.nls$probeNullPlayerDrops
					+ " turnedDX=" + Math.round(this.nls$probeTurnedAbsDx)
					+ " rawMode=" + rawMode
					+ " cursorMode=" + cursorMode
			);
			this.nls$probeWindowStartMs = now;
			this.nls$probeMoves = 0;
			this.nls$probeIgnoreDrops = 0;
			this.nls$probeInactiveDrops = 0;
			this.nls$probeRawAbsDx = 0.0;
			this.nls$probePolls = 0;
			this.nls$probeTurns = 0;
			this.nls$probeNullPlayerDrops = 0;
			this.nls$probeTurnedAbsDx = 0.0;
		}
	}
}
