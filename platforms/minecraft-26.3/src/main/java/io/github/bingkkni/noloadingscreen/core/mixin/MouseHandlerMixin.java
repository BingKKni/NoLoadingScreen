package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;

/** Input scheduling moved to SDLEventHandler in 26.3; bind placeholder for button and scroll callbacks. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@WrapMethod(method = "onButton")
	private void nls$bindPlaceholderButton(final long handle, final MouseButtonInfo buttonInfo, final int action, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(handle, buttonInfo, action);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	@WrapMethod(method = "onScroll")
	private void nls$scrollPlaceholder(final long handle, final double x, final double y, final Operation<Void> original) {
		// Vanilla handles wheel sensitivity, fractional deltas and GUI scrolling correctly, but
		// ignores hotbar scrolling when player is null. The scroll path itself sends no packets.
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(handle, x, y);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
