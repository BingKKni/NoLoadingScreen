package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.TransferHud;
import net.minecraft.client.gui.NewChatGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NewChatGui.class)
public abstract class NewChatGuiMixin {
	@Inject(method = "clearMessages", at = @At("HEAD"), cancellable = true)
	private void nls$keepLiveTransferChat(final boolean clearSentMsgHistory, final CallbackInfo ci) {
		if (TransferHud.retained()) {
			ci.cancel();
		}
	}
}
