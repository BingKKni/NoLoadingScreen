package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.TransferHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** 26.2+ 客户端界面、聊天与覆盖层访问适配。 */
public final class ClientUi {
	private ClientUi() {}

	public interface TickScreenAccess {
		void nls$setTickScreen(@Nullable Screen screen);
	}

	public static void initTickScreen(final Minecraft client, final Screen screen) {
		var window = client.getWindow();
		screen.init(window.getGuiScaledWidth(), window.getGuiScaledHeight());
	}

	public static void setTickScreen(final Minecraft client, final @Nullable Screen screen) {
		((TickScreenAccess) client.gui).nls$setTickScreen(screen);
	}

	public static @Nullable Screen screen(final Minecraft client) { return client.gui.screen(); }
	public static @Nullable Overlay overlay(final Minecraft client) { return client.gui.overlay(); }
	public static void setScreen(final Minecraft client, final @Nullable Screen screen) { client.gui.setScreen(screen); }
	public static ChatComponent chat(final Minecraft client) { return client.gui.hud.getChat(); }
	public static void openChat(final Minecraft client, final ChatComponent.ChatMethod method) { client.gui.openChatScreen(method); }
	public static void systemMessage(final Minecraft client, final Component message) { client.gui.chatListener().handleSystemMessage(message, false); }
	public static void localMessage(final ChatComponent chat, final Component message) { chat.addClientSystemMessage(message); }
	public static Component savingLevel() { return Gui.SAVING_LEVEL; }
	public static boolean isSavingScreen(final @Nullable Screen screen) {
		return screen instanceof GenericMessageScreen && savingLevel().equals(screen.getTitle());
	}

	public static void resetTransferOverlays(final Minecraft client) {
		client.gui.hud.getBossOverlay().reset();
		client.gui.hud.getTabList().reset();
	}

	public static TransferHud.@Nullable TextEffects hudTextEffects(final Minecraft client) {
		return client.gui.hud instanceof TransferHud.TextEffects effects ? effects : null;
	}
}
