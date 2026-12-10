package io.github.bingkkni.noloadingscreen.compat.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Detaches the old world before binding a new one so Sodium ports skip redundant old-world rebuilds. */
@Mixin(WorldRenderer.class)
public abstract class RendererWorldHandoffMixin {
	@Shadow @Nullable private ClientWorld level;
	@Shadow public abstract void setLevel(@Nullable ClientWorld level);

	@Unique private boolean nls$detaching;

	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$detachBeforeWorldReplacement(@Nullable final ClientWorld incoming, final CallbackInfo ci) {
		if (!this.nls$detaching
			&& this.level != null
			&& incoming != null
			&& this.level != incoming
			&& NoLoadingScreen.acceleratesLoading()) {
			this.nls$detaching = true;
			try {
				this.setLevel(null);
			} finally {
				this.nls$detaching = false;
			}
		}
	}
}
