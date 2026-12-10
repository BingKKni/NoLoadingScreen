package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.TransferHud;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.LoadingGui;
import net.minecraft.client.gui.NewChatGui;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TranslationTextComponent;

/** Typed access to client UI ownership on Minecraft 1.16.5. */
public final class ClientUi {
	private static final ITextComponent SAVING_LEVEL = new TranslationTextComponent("menu.savingLevel");

	private ClientUi() {}

	@Nullable
	public static Screen screen(final Minecraft client) {
		return client.screen;
	}

	@Nullable
	public static LoadingGui overlay(final Minecraft client) {
		return client.getOverlay();
	}

	public static void setScreen(final Minecraft client, @Nullable final Screen screen) {
		client.setScreen(screen);
	}

	public static NewChatGui chat(final Minecraft client) {
		return client.gui.getChat();
	}

	public static void openChat(final Minecraft client, final String initialText) {
		client.setScreen(new ChatScreen(initialText));
	}

	public static void systemMessage(final Minecraft client, final ITextComponent message) {
		client.gui.getChat().addMessage(message);
	}

	public static ITextComponent savingLevel() {
		return SAVING_LEVEL;
	}

	public static void resetTransferOverlays(final Minecraft client) {
		client.gui.getBossOverlay().reset();
		client.gui.getTabList().reset();
	}

	@Nullable
	public static TransferHud.TextEffects hudTextEffects(final Minecraft client) {
		return client.gui instanceof TransferHud.TextEffects
			? (TransferHud.TextEffects) client.gui
			: null;
	}
}
