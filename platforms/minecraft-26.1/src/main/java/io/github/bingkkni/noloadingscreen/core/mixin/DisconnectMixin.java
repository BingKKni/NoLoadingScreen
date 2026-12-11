package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class DisconnectMixin {
	@WrapMethod(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V")
	private void nls$disconnect(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final Operation<Void> original
	) {
		NoLoadingScreen.onDisconnected();
		SavingWorldView.capture();
		try {
			original.call(screen, keepResourcePacks, stopSound);
		} finally {
			SavingWorldView.finish();
		}
	}

	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$showSavingWorld(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		SavingWorldView.install();
	}

	@WrapOperation(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;onDisconnected()V")
	)
	private void nls$detachRetainedScene(final Gui gui, final Operation<Void> original) {
		original.call(gui);
		if (SavingWorldView.pending()) ((Minecraft) (Object) this).level = null;
	}

	@Redirect(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V")
	)
	private void nls$interactiveSaveFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		if (SavingWorldView.retainingScene()) LoadingWaitLoop.frame(minecraft);
		else WaitFrame.draw(minecraft, advanceGameTime);
	}

	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreenAndShow(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$savingFinished(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		SavingWorldView.finish();
	}
}
