package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.KeyboardListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(KeyboardListener.class)
public abstract class KeyboardListenerMixin {
	@Inject(method = "handleDebugKeys", at = @At("HEAD"), cancellable = true)
	private void nls$blockLoadingDebugActions(final int key, final CallbackInfoReturnable<Boolean> cir) {
		if (PlaceholderWorld.active()) {
			cir.setReturnValue(Boolean.TRUE);
		}
	}
}
