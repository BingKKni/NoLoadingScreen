package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.1 断线与保存世界流程钩子，驱动保存期保留画面与资源回收。 */
@Mixin(Minecraft.class)
public abstract class DisconnectMixin {
	// 包裹完整断线流程，捕获保存画面并在 finally 结束状态
	@WrapMethod(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V")
	private void nls$disconnect(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final Operation<Void> original
	) {
		NoLoadingScreen.onDisconnected();
		SavingWorldView.capture();
		try {
			original.call(screen, keepResourcePacks, stopSound);
		} finally {
			// 无论正常结束或异常退出均释放保存视图
			SavingWorldView.finish();
		}
	}

	// 切换保存界面时挂载保存期保留场景
	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$showSavingWorld(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		SavingWorldView.install();
	}

	// 通知 HUD 断线后若处于保存挂起态，先解绑原 level 引用
	@WrapOperation(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;onDisconnected()V")
	)
	private void nls$detachRetainedScene(final Gui gui, final Operation<Void> original) {
		original.call(gui);
		if (SavingWorldView.pending()) ((Minecraft) (Object) this).level = null;
	}

	// 保存等待循环中按是否保留场景选择交互帧或普通等待帧
	@Redirect(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V")
	)
	private void nls$interactiveSaveFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		if (SavingWorldView.retainingScene()) LoadingWaitLoop.frame(minecraft);
		else WaitFrame.draw(minecraft, advanceGameTime);
	}

	// 保存完成即将切回目标界面前收尾保存视图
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
