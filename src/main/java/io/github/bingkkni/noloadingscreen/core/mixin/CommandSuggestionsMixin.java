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
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 为本地 /nls 命令提供语法高亮与补全建议，并在加载期屏蔽远端补全。 */
@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin {
	@Shadow @Final private EditBox input;
	@Shadow @Final private Screen screen;
	@Shadow @Final private List<FormattedCharSequence> commandUsage;
	@Shadow private ParseResults<ClientSuggestionProvider> currentParse;
	@Shadow private CompletableFuture<Suggestions> pendingSuggestions;
	@Shadow private boolean allowSuggestions;
	@Shadow private boolean keepSuggestions;
	@Shadow public abstract void setAllowSuggestions(boolean allow);
	@Shadow public abstract void showSuggestions(boolean narrate);
	@Unique private boolean nls$localHighlight;

	// 加载期仅跑本地 /nls 补全，正常游戏时叠加本地高亮
	@WrapMethod(method = "updateCommandInfo")
	private void nls$updateSuggestions(final Operation<Void> original) {
		boolean chat = this.screen instanceof ChatScreen;
		String text = this.input.getValue();
		if (!NoLoadingScreen.isLoading()) {
			if (this.nls$localHighlight) this.currentParse = null;
			this.nls$localHighlight = false;
			original.call();
			if (chat) {
				ParseResults<ClientSuggestionProvider> highlighted = SettingsCommand.highlight(text, this.currentParse);
				this.nls$localHighlight = highlighted != this.currentParse;
				this.currentParse = highlighted;
				if (this.nls$localHighlight) this.commandUsage.clear();
			}
			return;
		}

		this.currentParse = chat ? SettingsCommand.highlight(text, null) : null;
		this.nls$localHighlight = this.currentParse != null;
		this.commandUsage.clear();
		if (this.keepSuggestions) return;
		this.input.setSuggestion(null);
		boolean allowed = this.allowSuggestions;
		this.setAllowSuggestions(false);
		this.setAllowSuggestions(allowed);
		this.pendingSuggestions = chat ? SettingsCommand.complete(text, this.input.getCursorPosition()) : Suggestions.empty();
		if (allowed) this.showSuggestions(false);
	}

	// 将本地 /nls 补全候选项合并进远端命令建议
	@WrapOperation(method = "updateCommandInfo", at = @At(value = "INVOKE",
		target = "Lcom/mojang/brigadier/CommandDispatcher;getCompletionSuggestions(Lcom/mojang/brigadier/ParseResults;I)Ljava/util/concurrent/CompletableFuture;"))
	private CompletableFuture<Suggestions> nls$mergeLocalSuggestions(
		final CommandDispatcher<ClientSuggestionProvider> dispatcher, final ParseResults<ClientSuggestionProvider> parse,
		final int cursor, final Operation<CompletableFuture<Suggestions>> original
	) {
		CompletableFuture<Suggestions> remote = original.call(dispatcher, parse, cursor);
		return this.screen instanceof ChatScreen ? SettingsCommand.merge(this.input.getValue(), cursor, remote) : remote;
	}

	// 加载期或解析为空时跳过用法提示刷新
	@Inject(method = "updateUsageInfo", at = @At("HEAD"), cancellable = true)
	private void nls$ignoreRetiredSuggestions(final CallbackInfo ci) {
		if (this.currentParse == null || NoLoadingScreen.isLoading()) ci.cancel();
	}
}
