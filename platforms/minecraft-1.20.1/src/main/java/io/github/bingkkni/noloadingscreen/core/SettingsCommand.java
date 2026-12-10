package io.github.bingkkni.noloadingscreen.core;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.SharedSuggestionProvider;

/** Recognises local settings shortcut commands without modifying the server command tree (1.18.2 - 1.20.1). */
public final class SettingsCommand {
	private static final CommandDispatcher<SharedSuggestionProvider> EMPTY_DISPATCHER = new CommandDispatcher<>();

	private SettingsCommand() {}

	public static boolean matches(final String message) {
		return switch (message.strip()) {
			case "/nls", "/noloadingscreen", "/noloadscreens" -> true;
			default -> false;
		};
	}

	public static boolean execute(final String message) {
		if (!matches(message)) return false;
		ClientUi.setScreen(Minecraft.getInstance(), new NoLoadingScreenOptionsScreen(null));
		return true;
	}

	public static ParseResults<SharedSuggestionProvider> parse(final String message) {
		StringReader reader = new StringReader(message);
		reader.setCursor(message.indexOf('/') + 1);
		ClientPacketListener connection = NoLoadingScreen.isLoading() ? null : Minecraft.getInstance().getConnection();
		return connection == null
			? EMPTY_DISPATCHER.parse(reader, null)
			: connection.getCommands().parse(reader, connection.getSuggestionsProvider());
	}
}
