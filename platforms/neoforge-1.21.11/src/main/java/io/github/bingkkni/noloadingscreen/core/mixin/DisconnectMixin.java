package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.platform.DisconnectHandoff;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.11 断开连接与保存世界期间的画面保持挂钩。 */
@Mixin(Minecraft.class)
public abstract class DisconnectMixin {
	// 断连前捕获保存态视图，并在 finally 中释放
	@WrapMethod(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V")
	private void nls$disconnect(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final Operation<Void> original
	) {
		NoLoadingScreen.onDisconnected();
		SavingWorldView.capture();
		try {
			original.call(screen, keepResourcePacks, stopSound);
		} finally {
			// 确保异常与正常退出均清理保存态视图
			SavingWorldView.finish();
		}
	}

	// 切换保存屏幕时释放实时字段并挂载保存视图
	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$showSavingWorld(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		DisconnectHandoff.releaseLiveFields((Minecraft) (Object) this);
		SavingWorldView.install();
	}

	// 保存等待循环中按场景状态驱动等待帧渲染
	@Redirect(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$interactiveSaveFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		if (SavingWorldView.retainingScene()) LoadingWaitLoop.frame(minecraft);
		else WaitFrame.draw(minecraft, advanceGameTime);
	}

	// 保存完成展示目标屏幕前结束保存态视图
	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreenAndShow(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$savingFinished(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		SavingWorldView.finish();
	}
}
