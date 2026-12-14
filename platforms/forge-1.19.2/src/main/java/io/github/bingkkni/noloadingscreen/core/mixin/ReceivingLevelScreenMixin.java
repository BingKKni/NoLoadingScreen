package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 跟踪 1.18.2–1.19.2 原版 ReceivingLevelScreen 关闭事件（进服加速关闭时）。 */
@Mixin(ReceivingLevelScreen.class)
public abstract class ReceivingLevelScreenMixin {
	// 原版接收地形屏关闭后通知进图就绪
	@Inject(
		method = "tick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/ReceivingLevelScreen;onClose()V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$vanillaReady(final CallbackInfo ci) {
		NoLoadingScreen.onVanillaReceivingScreenClosed();
	}
}
