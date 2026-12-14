package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 拦截 1.18.2 本地玩家 tick 与位移，并保护 LocalPlayer#chat(String)。 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	// 加载未就绪时冻结玩家 tick，仅允许视角跟随
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void nls$followViewBeforeLoaded(final CallbackInfo ci) {
		if (NoLoadingScreen.beforePlayerTick((LocalPlayer) (Object) this)) {
			ci.cancel();
		}
	}

	// aiStep 前准备占位阶段位置锁定
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void nls$prepareHold(final CallbackInfo ci) {
		NoLoadingScreen.beforePlayerAiStep((LocalPlayer) (Object) this);
	}

	// aiStep 后按加载状态锁定或限域玩家坐标
	@Inject(method = "aiStep", at = @At("TAIL"))
	private void nls$holdPosition(final CallbackInfo ci) {
		NoLoadingScreen.onPlayerAiStep((LocalPlayer) (Object) this);
	}

	// 1.18.2 聊天入口共用 chat(String)，拦截 /nls 与加载期外发
	@WrapMethod(method = "chat")
	private void nls$guardChatAndCommand(final String message, final Operation<Void> original) {
		String trimmed = message.strip();
		if (SettingsCommand.execute(trimmed)) return;
		if (NoLoadingScreen.blockOutgoingMessage(trimmed.startsWith("/"))) return;
		original.call(message);
	}
}
