package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.brigadier.CommandDispatcher;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.CommandSuggestionHelper;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.command.ISuggestionProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Isolates command parsing while loading so ChatScreen never NPEs or emits CTabCompletePacket. */
@Mixin(CommandSuggestionHelper.class)
public abstract class CommandSuggestionHelperMixin {
	@Unique
	private static final CommandDispatcher<ISuggestionProvider> NLS_EMPTY_COMMANDS =
		new CommandDispatcher<ISuggestionProvider>();

	@Shadow @Final private Minecraft minecraft;
	@Unique private boolean nls$bound;

	@Inject(method = "updateCommandInfo", at = @At("HEAD"), cancellable = true)
	private void nls$bindStart(final CallbackInfo ci) {
		this.nls$bound = PlaceholderWorld.bind();
		if (this.minecraft.player == null || this.minecraft.player.connection == null) {
			if (this.nls$bound) {
				this.nls$bound = false;
				PlaceholderWorld.unbind();
			}
			ci.cancel();
		}
	}

	@Inject(method = "updateCommandInfo", at = @At("RETURN"))
	private void nls$bindEnd(final CallbackInfo ci) {
		if (this.nls$bound) {
			this.nls$bound = false;
			PlaceholderWorld.unbind();
		}
	}

	@Redirect(
		method = "updateCommandInfo",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/network/play/ClientPlayNetHandler;getCommands()Lcom/mojang/brigadier/CommandDispatcher;"
		)
	)
	private CommandDispatcher<ISuggestionProvider> nls$isolateCommandsDuringLoad(final ClientPlayNetHandler handler) {
		return NoLoadingScreen.isLoading() ? NLS_EMPTY_COMMANDS : handler.getCommands();
	}
}
