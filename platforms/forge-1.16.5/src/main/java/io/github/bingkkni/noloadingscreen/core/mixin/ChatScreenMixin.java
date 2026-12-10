package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.gui.screen.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
	@Unique private boolean nls$initBound;
	@Unique private boolean nls$clickBound;

	@Inject(method = "init", at = @At("HEAD"))
	private void nls$bindInitStart(final CallbackInfo ci) {
		this.nls$initBound = PlaceholderWorld.bind();
	}

	@Inject(method = "init", at = @At("RETURN"))
	private void nls$bindInitEnd(final CallbackInfo ci) {
		if (this.nls$initBound) {
			this.nls$initBound = false;
			PlaceholderWorld.unbind();
		}
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"))
	private void nls$bindClickStart(
		final double mouseX, final double mouseY, final int button, final CallbackInfoReturnable<Boolean> cir
	) {
		this.nls$clickBound = PlaceholderWorld.bind();
	}

	@Inject(method = "mouseClicked", at = @At("RETURN"))
	private void nls$bindClickEnd(
		final double mouseX, final double mouseY, final int button, final CallbackInfoReturnable<Boolean> cir
	) {
		if (this.nls$clickBound) {
			this.nls$clickBound = false;
			PlaceholderWorld.unbind();
		}
	}
}
