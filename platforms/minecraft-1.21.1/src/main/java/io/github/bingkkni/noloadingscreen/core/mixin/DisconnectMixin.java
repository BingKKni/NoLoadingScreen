package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.DisconnectHandoff;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.1 disconnect saving-world retention across IntegratedServer shutdown. */
@Mixin(Minecraft.class)
public abstract class DisconnectMixin {
	@Unique private @Nullable ClientLevel nls$savingLevel;

	@WrapMethod(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V")
	private void nls$disconnect(
		final Screen screen, final boolean keepResourcePacks, final Operation<Void> original
	) {
		Minecraft client = (Minecraft) (Object) this;
		NoLoadingScreen.onDisconnected();
		SavingWorldView.capture();
		this.nls$savingLevel = SavingWorldView.pending() ? client.level : null;
		try {
			original.call(screen, keepResourcePacks);
		} finally {
			this.nls$savingLevel = null;
			SavingWorldView.finish();
		}
	}

	@WrapOperation(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;resetData()V")
	)
	private void nls$keepCameraForSaving(final GameRenderer renderer, final Operation<Void> original) {
		if (!SavingWorldView.pending()) original.call(renderer);
	}

	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screens/Screen;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$showSavingWorld(
		final Screen screen, final boolean keepResourcePacks, final CallbackInfo ci
	) {
		Minecraft client = (Minecraft) (Object) this;
		DisconnectHandoff.releaseLiveFields(client);
		SavingWorldView.install();
		if (SavingWorldView.retainingScene() && SavingWorldView.isSavingScreen(ClientUi.screen(client))) {
			ClientUi.setScreen(client, null);
		}
	}

	@ModifyExpressionValue(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;",
			opcode = Opcodes.GETFIELD
		)
	)
	private ClientLevel nls$enterServerShutdownWait(final ClientLevel current) {
		return current != null ? current : (SavingWorldView.retainingScene() ? this.nls$savingLevel : null);
	}

	@Redirect(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$interactiveSaveFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		if (SavingWorldView.retainingScene()) LoadingWaitLoop.frame(minecraft);
		else WaitFrame.draw(minecraft, advanceGameTime);
	}

	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;onDisconnected()V")
	)
	private void nls$savingFinished(
		final Screen screen, final boolean keepResourcePacks, final CallbackInfo ci
	) {
		Minecraft client = (Minecraft) (Object) this;
		boolean wasVisible = SavingWorldView.retainingScene();
		this.nls$savingLevel = null;
		SavingWorldView.finish();
		if (wasVisible && ClientUi.screen(client) == null && screen != null && !SavingWorldView.isSavingScreen(screen)) {
			ClientUi.setScreen(client, screen);
		}
	}
}
