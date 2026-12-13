package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Screen transitions, placeholder HUD ticking, and fallback screen stripping (26.2+). */
@Mixin(Gui.class)
public abstract class GuiMixin implements ClientUi.TickScreenAccess {
	@Shadow private Screen screen;

	@Override
	public void nls$setTickScreen(final Screen screen) {
		this.screen = screen;
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;tick(Z)V"))
	private void nls$tickPlaceholderHud(final Hud hud, final boolean paused, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(hud, paused);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;tick()V"))
	private void nls$tickLocalInventory(final Screen screen, final Operation<Void> original) {
		if (!(screen instanceof LoadingInventoryScreen || screen instanceof LoadingCreativeInventoryScreen)) {
			original.call(screen);
			return;
		}
		if (!PlaceholderWorld.bind()) return;
		try {
			original.call(screen);
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	@WrapMethod(method = "setScreen")
	private void nls$returnToPlaceholder(final Screen screen, final Operation<Void> original) {
		ScreenTransitions.setScreen(screen, original);
	}

	@ModifyExpressionValue(
		method = "setScreen",
		at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/Gui;clientLevelTeardownInProgress:Z")
	)
	private boolean nls$allowLocalSavingUi(final boolean teardown) {
		return teardown && !(SavingWorldView.retainingScene()
			&& Minecraft.getInstance().player != null
			&& PlaceholderWorld.owns(Minecraft.getInstance().player));
	}

	@WrapOperation(
		method = "setScreen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;releaseMouse()V")
	)
	private void nls$keepTransferMouse(final MouseHandler mouse, final Operation<Void> original) {
		if (!ScreenTransitions.keepsTransferInput()) original.call(mouse);
	}

	@Redirect(
		method = "setScreen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;releaseAll()V")
	)
	private void nls$keepHeldTransferKeys() {
		if (!ScreenTransitions.keepsTransferInput()) KeyMapping.releaseAll();
	}

	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen nls$interceptScreen(final Screen screen) {
		return ScreenTransitions.intercept(screen);
	}

	@WrapOperation(
		method = "extractRenderState",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"
		),
		require = 0
	)
	private void nls$stripMountedScreen(
		final Screen screen, final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick,
		final Operation<Void> original
	) {
		if (NoLoadingScreen.acceleratesLoading()
			&& screen instanceof LevelLoadingScreen loadingScreen
			&& Minecraft.getInstance().level == null) {
			LevelLoadTracker tracker = LoadingHud.trackerOf(loadingScreen);
			screen.extractBackground(graphics, mouseX, mouseY, partialTick);
			LoadingHud.draw(new LoadingCanvas(graphics), tracker);
			return;
		}
		original.call(screen, graphics, mouseX, mouseY, partialTick);
	}
}
