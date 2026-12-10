package io.github.bingkkni.noloadingscreen.core;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.command.ISuggestionProvider;

/** Recognises local /nls settings shortcut commands without modifying the server command tree (Java 8). */
public final class SettingsCommand {
	private static final CommandDispatcher<ISuggestionProvider> EMPTY_DISPATCHER =
		new CommandDispatcher<ISuggestionProvider>();

	private SettingsCommand() {}

	public static boolean matches(final String message) {
		if (message == null) return false;
		String trimmed = message.trim();
		return "/nls".equals(trimmed)
			|| "/noloadingscreen".equals(trimmed)
			|| "/noloadscreens".equals(trimmed);
	}

	public static boolean execute(final String message) {
		if (!matches(message)) return false;
		Minecraft minecraft = Minecraft.getInstance();
		ClientUi.setScreen(minecraft, new NoLoadingScreenOptionsScreen(ClientUi.screen(minecraft)));
		return true;
	}

	public static ParseResults<ISuggestionProvider> parse(final String message) {
		StringReader reader = new StringReader(message);
		reader.setCursor(message.indexOf('/') + 1);
		ClientPlayNetHandler connection = NoLoadingScreen.isLoading() ? null : Minecraft.getInstance().getConnection();
		return connection == null
			? EMPTY_DISPATCHER.parse(reader, null)
			: connection.getCommands().parse(reader, connection.getSuggestionsProvider());
	}
}
