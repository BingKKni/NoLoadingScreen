package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.TransferHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.world.entity.HumanoidArm;
import org.jspecify.annotations.Nullable;

/** Typed access to client UI ownership and legacy chat components for Minecraft 1.18.2. */
public final class ClientUi {
	private static final Component SAVING_LEVEL = new TranslatableComponent("menu.savingLevel");
	private static final Component ABORT_CONNECTION = new TranslatableComponent("connect.aborted");

	private ClientUi() {}

	public static MutableComponent translatable(final String key) {
		return new TranslatableComponent(key);
	}

	public static MutableComponent literal(final String text) {
		return new TextComponent(text);
	}

	public static Component savingLevel() {
		return SAVING_LEVEL;
	}

	public static Component abortConnection() {
		return ABORT_CONNECTION;
	}

	public static HumanoidArm mainHand(final Options options) {
		return options.mainHand;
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

	public static void openChat(final Minecraft client, final String initialText) {
		client.setScreen(new ChatScreen(initialText));
	}

	public static void systemMessage(final Minecraft client, final Component message) {
		client.gui.getChat().addMessage(message);
	}

	public static void localMessage(final ChatComponent chat, final Component message) {
		chat.addMessage(message);
	}

	public static void resetTransferOverlays(final Minecraft client) {
		client.gui.getBossOverlay().reset();
		client.gui.getTabList().reset();
	}

	public static TransferHud.@Nullable TextEffects hudTextEffects(final Minecraft client) {
		return client.gui instanceof TransferHud.TextEffects effects ? effects : null;
	}
}
