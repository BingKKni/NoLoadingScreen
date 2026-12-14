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

/** 1.21 客户端界面切换、HUD 步进与跨服输入保持挂钩。 */
@Mixin(Minecraft.class)
public abstract class GuiMixin {
	// 占位阶段驱动 HUD tick 并在 finally 解绑
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;tick(Z)V"))
	private void nls$tickPlaceholderHud(final Gui hud, final boolean paused, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(hud, paused);
		} finally {
			// 恢复真实世界字段
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 仅对本地占位背包界面临时绑定占位世界执行 tick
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
			// 恢复真实世界字段
			PlaceholderWorld.unbind();
		}
	}

	// 统一接管 setScreen 以按策略返回占位世界
	@WrapMethod(method = "setScreen")
	private void nls$returnToPlaceholder(final Screen screen, final Operation<Void> original) {
		ScreenTransitions.setScreen(screen, original);
	}

	// 保存态保留占位玩家时放行本地界面打开
	@ModifyExpressionValue(
		method = "setScreen",
		at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;clientLevelTeardownInProgress:Z")
	)
	private boolean nls$allowLocalSavingUi(final boolean teardown) {
		return teardown && !(SavingWorldView.retainingScene()
			&& Minecraft.getInstance().player != null
			&& PlaceholderWorld.owns(Minecraft.getInstance().player));
	}

	// 跨服保留输入期间禁止释放鼠标捕获
	@WrapOperation(
		method = "setScreen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;releaseMouse()V")
	)
	private void nls$keepTransferMouse(final MouseHandler mouse, final Operation<Void> original) {
		if (!ScreenTransitions.keepsTransferInput()) original.call(mouse);
	}

	// 跨服保留输入期间禁止清空按住的按键
	@Redirect(
		method = "setScreen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;releaseAll()V")
	)
	private void nls$keepHeldTransferKeys() {
		if (!ScreenTransitions.keepsTransferInput()) KeyMapping.releaseAll();
	}

	// 入口拦截并改写目标加载屏幕
	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen nls$interceptScreen(final Screen screen) {
		return ScreenTransitions.intercept(screen);
	}
}
