package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerEntity.class)
public abstract class ClientPlayerEntityMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void nls$followViewBeforeLoaded(final CallbackInfo ci) {
		if (NoLoadingScreen.beforePlayerTick((ClientPlayerEntity) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "aiStep", at = @At("HEAD"))
	private void nls$prepareHold(final CallbackInfo ci) {
		NoLoadingScreen.beforePlayerAiStep((ClientPlayerEntity) (Object) this);
	}

	@Inject(method = "aiStep", at = @At("TAIL"))
	private void nls$holdPosition(final CallbackInfo ci) {
		NoLoadingScreen.onPlayerAiStep((ClientPlayerEntity) (Object) this);
	}

	@Inject(method = "chat", at = @At("HEAD"), cancellable = true)
	private void nls$interceptOutgoingChat(final String message, final CallbackInfo ci) {
		if (message == null) return;
		String trimmed = message.trim();
		if (SettingsCommand.execute(trimmed)) {
			ci.cancel();
			return;
		}
		if (!trimmed.isEmpty() && NoLoadingScreen.blockOutgoingMessage(trimmed.startsWith("/"))) {
			ci.cancel();
		}
	}
}
