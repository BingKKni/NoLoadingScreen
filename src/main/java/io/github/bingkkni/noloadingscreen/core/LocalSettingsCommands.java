package io.github.bingkkni.noloadingscreen.core;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** 纯本地 /nls 设置命令的 Brigadier 解析、高亮与补全合并。 */
final class LocalSettingsCommands<S> {
	private static final List<String> ALIASES = Arrays.asList("nls", "noloadingscreen", "noloadscreens");
	private final CommandDispatcher<S> dispatcher = new CommandDispatcher<>();

	LocalSettingsCommands() {
		for (String alias : ALIASES) {
			dispatcher.register(LiteralArgumentBuilder.<S>literal(alias).executes(context -> 1));
		}
	}

	static boolean matches(final String message) {
		String text = message.trim();
		return text.startsWith("/") && ALIASES.contains(text.substring(1));
	}

	CompletableFuture<Suggestions> complete(final String input, final int cursor) {
		if (!input.startsWith("/") || cursor < 1) return Suggestions.empty();
		return dispatcher.getCompletionSuggestions(dispatcher.parse(reader(input), null), cursor);
	}

	ParseResults<S> highlight(final String input, final ParseResults<S> remote) {
		if (!input.startsWith("/")) return remote;
		ParseResults<S> local = dispatcher.parse(reader(input), null);
		if (matches(input)) {
			// 将尾随空格纳入有效区段，避免标红
			return highlightToEnd(input, local);
		}
		if (remote != null && remote.getReader().getCursor() > 1) return remote;
		String prefix = input.substring(1);
		for (String alias : ALIASES) {
			if (alias.startsWith(prefix)) return highlightToEnd(input, local);
		}
		return remote;
	}

	private ParseResults<S> highlightToEnd(final String input, final ParseResults<S> parse) {
		StringReader reader = new StringReader(input);
		reader.setCursor(input.length());
		return new ParseResults<>(parse.getContext(), reader, parse.getExceptions());
	}

	private static StringReader reader(final String input) {
		StringReader reader = new StringReader(input);
		reader.skip();
		return reader;
	}

	CompletableFuture<Suggestions> merge(final String input, final int cursor,
		final CompletableFuture<Suggestions> remote) {
		return complete(input, cursor).thenCompose(local -> {
			if (local.isEmpty()) return remote;
			return remote.thenApply(server -> {
				Suggestions merged = Suggestions.merge(input, Arrays.asList(server, local));
				Map<String, Suggestion> unique = new LinkedHashMap<>();
				for (Suggestion suggestion : merged.getList()) {
					unique.merge(suggestion.getText(), suggestion,
						(first, second) -> first.getTooltip() != null ? first : second);
				}
				return new Suggestions(merged.getRange(), new ArrayList<>(unique.values()));
			});
		});
	}
}
