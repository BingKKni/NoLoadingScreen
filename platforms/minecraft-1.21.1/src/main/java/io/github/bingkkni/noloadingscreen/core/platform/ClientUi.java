package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.mixin.MinecraftFrameAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** 1.21.1 客户端界面、聊天与跨服 HUD 操作适配。 */
public final class ClientUi {
	private ClientUi() {}

	public static void initTickScreen(final Minecraft client, final Screen screen) {
		var window = client.getWindow();
		screen.init(client, window.getGuiScaledWidth(), window.getGuiScaledHeight());
	}

	public static void setTickScreen(final Minecraft client, final @Nullable Screen screen) {
		client.screen = screen;
	}

	public static @Nullable Screen screen(final Minecraft client) {
		return client.screen;
	}

	public static @Nullable Overlay overlay(final Minecraft client) {
		return client.getOverlay();
	}

	public static void setScreen(final Minecraft client, final @Nullable Screen screen) {
		client.setScreen(screen);
	}

	public static ChatComponent chat(final Minecraft client) {
		return client.gui.getChat();
	}

	public static void openChat(final Minecraft client, final boolean command) {
		((MinecraftFrameAccessor) client).nls$openChatScreen(command ? "/" : "");
	}

	public static void systemMessage(final Minecraft client, final Component message) {
		client.getChatListener().handleSystemMessage(message, false);
	}

	public static void localMessage(final ChatComponent chat, final Component message) {
		chat.addMessage(message);
	}

	public static Component savingLevel() {
		return Component.translatable("menu.savingLevel");
	}

	public static boolean isSavingScreen(final @Nullable Screen screen) {
		return screen instanceof GenericMessageScreen && savingLevel().equals(screen.getTitle());
	}

	public static void resetTransferOverlays(final Minecraft client) {
		client.gui.getBossOverlay().reset();
		client.gui.getTabList().reset();
	}

	public static TransferHud.@Nullable TextEffects hudTextEffects(final Minecraft client) {
		return client.gui instanceof TransferHud.TextEffects effects ? effects : null;
	}
}
