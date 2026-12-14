package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.SDLEventHandler;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 26.3 同步等待循环保留输入，避免 RenderSystem.pumpEvents 提前清空队列。 */
@Mixin(Minecraft.class)
public abstract class WaitInputMixin {
	private static final String PUMP = "Lcom/mojang/blaze3d/systems/RenderSystem;pumpEvents(Lcom/mojang/blaze3d/platform/SDLEventHandler;)V";

	// 启动等待由本地交互帧轮询时跳过原版事件冲刷
	@WrapOperation(method = "doWorldLoad", at = @At(value = "INVOKE", target = PUMP))
	private void nls$keepBootInput(final SDLEventHandler handler, final Operation<Void> original) {
		if (!(LoadingWaitLoop.active() && PlaceholderWorld.active())) original.call(handler);
	}

	// 保存期保留场景时跳过原版事件冲刷，避免丢弃用户输入
	@WrapOperation(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At(value = "INVOKE", target = PUMP))
	private void nls$keepSaveInput(final SDLEventHandler handler, final Operation<Void> original) {
		if (!SavingWorldView.retainingScene()) original.call(handler);
	}
}
