package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.MouseHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHelper.class)
public abstract class MouseHelperMixin {
	@Unique private boolean nls$scrollBound;

	@Inject(method = "onScroll", at = @At("HEAD"))
	private void nls$bindScrollStart(final long window, final double xOffset, final double yOffset, final CallbackInfo ci) {
		this.nls$scrollBound = PlaceholderWorld.bind();
	}

	@Inject(method = "onScroll", at = @At("RETURN"))
	private void nls$bindScrollEnd(final long window, final double xOffset, final double yOffset, final CallbackInfo ci) {
		if (this.nls$scrollBound) {
			this.nls$scrollBound = false;
			PlaceholderWorld.unbind();
		}
	}
}
