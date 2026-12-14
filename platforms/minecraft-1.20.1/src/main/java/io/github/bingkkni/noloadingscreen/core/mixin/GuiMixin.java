package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 拦截 1.18.2–1.20.1 界面切换与占位 HUD/背包 tick 绑定。 */
@Mixin(Minecraft.class)
public abstract class GuiMixin {
	// HUD tick 期间临时绑定占位世界
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;tick(Z)V"))
	private void nls$tickPlaceholderHud(final Gui hud, final boolean paused, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(hud, paused);
		} finally {
			// 恢复绑定前的世界上下文
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 占位背包界面 tick 期间临时绑定占位世界
	@WrapOperation(
		method = "tick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/Screen;wrapScreenError(Ljava/lang/Runnable;Ljava/lang/String;Ljava/lang/String;)V"
		)
	)
	private void nls$tickLocalInventory(
		final Runnable tickAction,
		final String errorTitle,
		final String screenName,
		final Operation<Void> original
	) {
		Screen screen = ((Minecraft) (Object) this).screen;
		if (!(screen instanceof LoadingInventoryScreen || screen instanceof LoadingCreativeInventoryScreen)) {
			original.call(tickAction, errorTitle, screenName);
			return;
		}
		if (!PlaceholderWorld.bind()) return;
		try {
			original.call(tickAction, errorTitle, screenName);
		} finally {
			// 恢复绑定前的世界上下文
			PlaceholderWorld.unbind();
		}
	}

	// 统一接管 setScreen 并在挂载 ReceivingLevelScreen 时通知状态机
	@WrapMethod(method = "setScreen")
	private void nls$returnToPlaceholder(final Screen screen, final Operation<Void> original) {
		Minecraft client = (Minecraft) (Object) this;
		Screen previous = client.screen;
		ScreenTransitions.setScreen(screen, original);
		if (client.screen instanceof ReceivingLevelScreen receiving && (receiving != previous || receiving == screen)) {
			NoLoadingScreen.onReceivingScreenMounted(receiving);
		}
	}

	// 在 setScreen 入口拦截并改写目标加载界面
	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen nls$interceptScreen(final Screen screen) {
		return ScreenTransitions.intercept(screen);
	}
}
