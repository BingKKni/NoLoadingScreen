package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.screen.Screen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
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
	@WrapWithCondition(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screen/Screen;)V"))
	private boolean nls$closeChat(final Minecraft client, final Screen next) {
		return next != null || ClientUi.screen(client) == (Object) this;
	}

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
