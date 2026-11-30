package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestions;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Suppresses remote completion during loading while preserving local /nls syntax coloring. */
@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin {
	@Shadow @Final private EditBox input;
	@Shadow @Final private Screen screen;
	@Shadow @Final private List<FormattedCharSequence> commandUsage;
	@Shadow private ParseResults<ClientSuggestionProvider> currentParse;
	@Shadow private CompletableFuture<Suggestions> pendingSuggestions;
	@Shadow public abstract void hide();

	@WrapMethod(method = "updateCommandInfo")
	private void nls$suppressLoadingSuggestions(final Operation<Void> original) {
		if (!NoLoadingScreen.isLoading()) {
			original.call();
			return;
		}
		boolean local = this.screen instanceof ChatScreen && SettingsCommand.matches(this.input.getValue());
		this.currentParse = local ? SettingsCommand.parse(this.input.getValue()) : null;
		this.commandUsage.clear();
		this.input.setSuggestion(null);
		this.hide();
		this.pendingSuggestions = Suggestions.empty();
	}

	@WrapOperation(
		method = "updateCommandInfo",
		at = @At(
			value = "INVOKE",
			target = "Lcom/mojang/brigadier/CommandDispatcher;getCompletionSuggestions(Lcom/mojang/brigadier/ParseResults;I)Ljava/util/concurrent/CompletableFuture;"
		)
	)
	private CompletableFuture<Suggestions> nls$emptyLocalSuggestions(
		final CommandDispatcher<ClientSuggestionProvider> dispatcher,
		final ParseResults<ClientSuggestionProvider> parse,
		final int cursor,
		final Operation<CompletableFuture<Suggestions>> original
	) {
		return this.screen instanceof ChatScreen && SettingsCommand.matches(this.input.getValue())
			? Suggestions.empty()
			: original.call(dispatcher, parse, cursor);
	}

	@Inject(method = "updateUsageInfo", at = @At("HEAD"), cancellable = true)
	private void nls$ignoreRetiredSuggestions(final CallbackInfo ci) {
		if (this.currentParse == null || NoLoadingScreen.isLoading()) ci.cancel();
	}
}
