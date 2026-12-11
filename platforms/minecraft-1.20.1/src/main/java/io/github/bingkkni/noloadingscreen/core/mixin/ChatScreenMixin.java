package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Handles local /nls commands and blocks outgoing messages during world loading (1.20.1). */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
	@WrapWithCondition(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
	private boolean nls$closeChat(final Minecraft client, final Screen next) {
		return next != null || ClientUi.screen(client) == (Object) this;
	}

	@Shadow protected EditBox input;

	@WrapMethod(method = "handleChatInput")
	private boolean nls$blockLoadingChat(
		final String message, final boolean addToRecent, final Operation<Boolean> original
	) {
		String trimmed = message.strip();
		if (SettingsCommand.matches(trimmed)) {
			Minecraft minecraft = Minecraft.getInstance();
			if (addToRecent) ClientUi.chat(minecraft).addRecentChat(trimmed);
			if (this.input != null) this.input.setValue("");
			SettingsCommand.execute(trimmed);
			return false;
		}
		if (!message.isBlank() && NoLoadingScreen.blockOutgoingMessage(message.stripLeading().startsWith("/"))) {
			return false;
		}
		return NoLoadingScreen.isLoading() ? false : original.call(message, Boolean.valueOf(addToRecent)).booleanValue();
	}

	@WrapMethod(method = "init")
	private void nls$initLoadingChat(final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call();
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	@WrapMethod(method = "mouseClicked")
	private boolean nls$loadingChatClick(
		final double mouseX, final double mouseY, final int button, final Operation<Boolean> original
	) {
		boolean bound = PlaceholderWorld.bind();
		try {
			return original.call(Double.valueOf(mouseX), Double.valueOf(mouseY), Integer.valueOf(button)).booleanValue();
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
