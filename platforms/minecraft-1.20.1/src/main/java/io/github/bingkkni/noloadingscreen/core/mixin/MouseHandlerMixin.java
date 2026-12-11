package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Shadow @Final private Minecraft minecraft;
	@Shadow private double accumulatedDX;
	@Shadow private double accumulatedDY;

	@Inject(method = "turnPlayer()V", at = @At("HEAD"), cancellable = true)
	private void nls$discardPlayerlessTurn(final CallbackInfo ci) {
		if (this.minecraft.player == null) {
			this.accumulatedDX = 0.0;
			this.accumulatedDY = 0.0;
			ci.cancel();
		}
	}
	// Chain with other input hooks without changing their scheduling outside local waits.
	@WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"), require = 4)
	private void nls$dispatchWaitingMouse(final Minecraft minecraft, final Runnable input, final Operation<Void> original) {
		LoadingWaitLoop.dispatchInput(minecraft, input, original);
	}

	@WrapMethod(method = "onPress")
	private void nls$bindPlaceholderButton(final long window, final int button, final int action, final int modifiers, final Operation<Void> original) {
		// Button callbacks inspect the player even before the real world has joined.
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
}
