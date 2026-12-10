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

/** Holds local player ticks/position during world load and guards 1.19.2 signed chat/command methods. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void nls$followViewBeforeLoaded(final CallbackInfo ci) {
		if (NoLoadingScreen.beforePlayerTick((LocalPlayer) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "aiStep", at = @At("HEAD"))
	private void nls$prepareHold(final CallbackInfo ci) {
		NoLoadingScreen.beforePlayerAiStep((LocalPlayer) (Object) this);
	}

	@Inject(method = "aiStep", at = @At("TAIL"))
	private void nls$holdPosition(final CallbackInfo ci) {
		NoLoadingScreen.onPlayerAiStep((LocalPlayer) (Object) this);
	}

	@WrapMethod(method = "chatSigned")
	private void nls$blockChatSigned(
		final String message, final @Nullable Component preview, final Operation<Void> original
	) {
		if (!NoLoadingScreen.blockOutgoingMessage(false)) {
			original.call(message, preview);
		}
	}

	@WrapMethod(method = "commandSigned")
	private void nls$blockCommandSigned(
		final String command, final @Nullable Component preview, final Operation<Void> original
	) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return;
		original.call(command, preview);
	}

	@WrapMethod(method = "commandUnsigned")
	private boolean nls$blockCommandUnsigned(final String command, final Operation<Boolean> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return false;
		return original.call(command).booleanValue();
	}
}
