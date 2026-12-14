package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 拦截 1.19.2 本地玩家 tick 与位移，并保护签名聊天与指令入口。 */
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

	// 1.19.2 拦截签名聊天外发
	@WrapMethod(method = "chatSigned")
	private void nls$blockChatSigned(
		final String message, final @Nullable Component preview, final Operation<Void> original
	) {
		if (!NoLoadingScreen.blockOutgoingMessage(false)) {
			original.call(message, preview);
		}
	}

	// 1.19.2 拦截签名指令，优先本地执行 /nls
	@WrapMethod(method = "commandSigned")
	private void nls$blockCommandSigned(
		final String command, final @Nullable Component preview, final Operation<Void> original
	) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return;
		original.call(command, preview);
	}

	// 1.19.2 拦截未签名指令，优先本地执行 /nls
	@WrapMethod(method = "commandUnsigned")
	private boolean nls$blockCommandUnsigned(final String command, final Operation<Boolean> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return false;
		return original.call(command);
	}
}
