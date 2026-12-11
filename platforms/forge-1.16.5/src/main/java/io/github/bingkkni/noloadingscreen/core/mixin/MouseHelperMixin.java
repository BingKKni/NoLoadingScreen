package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHelper.class)
public abstract class MouseHelperMixin {
	@WrapMethod(method = "onPress")
	private void nls$bindPlaceholderButton(final long window, final int button, final int action, final int modifiers, final Operation<Void> original) {
		// Button callbacks also inspect the player while the real world is still absent.
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(window, button, action, modifiers);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	@WrapMethod(method = {"onScroll(JDD)V", "onMove(JDD)V"})
	private void nls$bindPlaceholderMouse(final long window, final double x, final double y, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(window, x, y);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	@WrapOperation(
		method = "turnPlayer",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;isWindowActive()Z")
	)
	private boolean nls$canTurnPlayer(final Minecraft minecraft, final Operation<Boolean> original) {
		return original.call(minecraft) && minecraft.player != null;
	}
}
