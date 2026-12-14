package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 26.1 界面与输入切换钩子，UI 归属在 Minecraft 上，策略复用共享层。 */
@Mixin(Minecraft.class)
public abstract class GuiMixin {
	// HUD tick 期间临时绑定占位世界并在 finally 解绑
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;tick(Z)V"))
	private void nls$tickPlaceholderHud(final Gui hud, final boolean paused, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(hud, paused);
		} finally {
			// 退出前恢复原世界绑定
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 本地占位背包界面 tick 前临时绑定占位世界并在 finally 解绑
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;tick()V"))
	private void nls$tickLocalInventory(final Screen screen, final Operation<Void> original) {
		if (!(screen instanceof LoadingInventoryScreen || screen instanceof LoadingCreativeInventoryScreen)) {
			original.call(screen);
			return;
		}
		if (!PlaceholderWorld.bind()) return;
		try {
			original.call(screen);
		} finally {
			// 退出前解除占位世界绑定
			PlaceholderWorld.unbind();
		}
	}

	// 委托共享层处理切屏及退回占位世界逻辑
	@WrapMethod(method = "setScreen")
	private void nls$returnToPlaceholder(final Screen screen, final Operation<Void> original) {
		ScreenTransitions.setScreen(screen, original);
	}

	// 保存期保留场景且使用占位玩家时放行本地界面切换
	@ModifyExpressionValue(
		method = "setScreen",
		at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;clientLevelTeardownInProgress:Z")
	)
	private boolean nls$allowLocalSavingUi(final boolean teardown) {
		return teardown && !(SavingWorldView.retainingScene()
			&& Minecraft.getInstance().player != null
			&& PlaceholderWorld.owns(Minecraft.getInstance().player));
	}

	// 跨服保留输入期间切屏不释放鼠标捕获
	@WrapOperation(
		method = "setScreen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;releaseMouse()V")
	)
	private void nls$keepTransferMouse(final MouseHandler mouse, final Operation<Void> original) {
		if (!ScreenTransitions.keepsTransferInput()) original.call(mouse);
	}

	// 跨服保留输入期间切屏不清空按住的按键
	@Redirect(
		method = "setScreen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;releaseAll()V")
	)
	private void nls$keepHeldTransferKeys() {
		if (!ScreenTransitions.keepsTransferInput()) KeyMapping.releaseAll();
	}

	// 在 setScreen 入口按加载状态拦截并替换目标界面
	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen nls$interceptScreen(final Screen screen) {
		return ScreenTransitions.intercept(screen);
	}
}
