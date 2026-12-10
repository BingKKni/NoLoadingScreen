package io.github.bingkkni.noloadingscreen.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Detaches the old world before binding a new one so Sodium/Embeddium/Rubidium skips a redundant old-world rebuild. */
@Mixin(LevelRenderer.class)
public abstract class RendererWorldHandoffMixin {
	@Shadow private @Nullable ClientLevel level;

	@WrapMethod(method = "setLevel")
	private void nls$detachBeforeWorldReplacement(
		final @Nullable ClientLevel incoming, final Operation<Void> original
	) {
		if (this.level != null
			&& incoming != null
			&& this.level != incoming
			&& NoLoadingScreen.acceleratesLoading()) {
			original.call((Object) null);
		}
		original.call(incoming);
	}
}
