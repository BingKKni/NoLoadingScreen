package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Intercepts local /nls commands and blocks outgoing messages while loading (1.16.5). */
@Mixin(Screen.class)
public abstract class ScreenMessageMixin {
	@Inject(method = "sendMessage(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true)
	private void nls$handleChatSubmission(final String message, final boolean addToChat, final CallbackInfo ci) {
		if (message == null) return;
		String trimmed = message.trim();
		if (SettingsCommand.matches(trimmed)) {
			Minecraft minecraft = Minecraft.getInstance();
			if (addToChat) {
				ClientUi.chat(minecraft).addRecentChat(trimmed);
			}
			if ((Object) this instanceof ChatScreen) {
				TextFieldWidget input = ((ChatScreenInputAccessor) this).nls$input();
				if (input != null) input.setValue("");
			}
			SettingsCommand.execute(trimmed);
			ci.cancel();
			return;
		}
		if (!trimmed.isEmpty() && NoLoadingScreen.blockOutgoingMessage(trimmed.startsWith("/"))) {
			ci.cancel();
			return;
		}
		if (NoLoadingScreen.isLoading()) {
			ci.cancel();
		}
	}
}
