package io.github.bingkkni.noloadingscreen.core;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.concurrent.CompletableFuture;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.command.ISuggestionProvider;

/** Opens client settings without modifying the server command tree. */
public final class SettingsCommand {
	private static final LocalSettingsCommands<ISuggestionProvider> LOCAL = new LocalSettingsCommands<>();

	private SettingsCommand() {}

	public static boolean matches(final String message) {
		return LocalSettingsCommands.matches(message);
	}

	public static boolean execute(final String message) {
		if (!matches(message)) return false;
		Minecraft minecraft = Minecraft.getInstance();
		ClientUi.setScreen(minecraft, new NoLoadingScreenOptionsScreen(ClientUi.screen(minecraft)));
		return true;
	}

	public static ParseResults<ISuggestionProvider> highlight(final String input, final ParseResults<ISuggestionProvider> remote) {
		return LOCAL.highlight(input, remote);
	}

	public static CompletableFuture<Suggestions> complete(final String input, final int cursor) {
		return LOCAL.complete(input, cursor);
	}

	public static CompletableFuture<Suggestions> merge(final String input, final int cursor,
		final CompletableFuture<Suggestions> remote) {
		return LOCAL.merge(input, cursor, remote);
	}
}
