package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.injection.Group;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Handles local /nls commands and blocks outgoing messages during world loading. */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
	@Group(name = "nls$chatClose", min = 1)
	@WrapWithCondition(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"), require = 0)
	private boolean nls$closeChat(final Minecraft client, final Screen next) {
		return next != null || ClientUi.screen(client) == (Object) this;
	}

	@Group(name = "nls$chatClose", min = 1)
	@WrapWithCondition(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"), require = 0, remap = false)
	private boolean nls$closeHudChat(final Gui client, final Screen next) {
		return next != null || ClientUi.screen(Minecraft.getInstance()) == (Object) this;
	}

	@Shadow protected EditBox input;

	@WrapMethod(method = "handleChatInput")
	private void nls$blockLoadingChat(
		final String message, final boolean addToRecent, final Operation<Void> original
	) {
		String trimmed = message.strip();
		if (SettingsCommand.matches(trimmed)) {
			Minecraft minecraft = Minecraft.getInstance();
			if (addToRecent) ClientUi.chat(minecraft).addRecentChat(trimmed);
			// Clear the submitted text so switching screens does not persist it as a draft.
			if (this.input != null) this.input.setValue("");
			SettingsCommand.execute(trimmed);
			return;
		}
		if (!message.isBlank() && NoLoadingScreen.blockOutgoingMessage(message.stripLeading().startsWith("/"))) {
			return;
		}
		if (!NoLoadingScreen.isLoading()) original.call(message, addToRecent);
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
		final MouseButtonEvent event, final boolean doubleClick, final Operation<Boolean> original
	) {
		boolean bound = PlaceholderWorld.bind();
		try {
			return original.call(event, doubleClick);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
