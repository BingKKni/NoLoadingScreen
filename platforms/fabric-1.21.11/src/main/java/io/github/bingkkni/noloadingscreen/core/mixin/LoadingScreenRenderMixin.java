package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 1.21.11 Fabric 在无占位世界时替换原版地形加载界面内容。 */
@Mixin(GameRenderer.class)
public abstract class LoadingScreenRenderMixin {
	// 无活跃世界时将 LevelLoadingScreen 替换为自定义加载 HUD
	@WrapOperation(
		method = "render",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/Screen;renderWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"
		)
	)
	private void nls$stripMountedScreen(
		final Screen screen,
		final GuiGraphics graphics,
		final int mouseX,
		final int mouseY,
		final float partialTick,
		final Operation<Void> original
	) {
		if (NoLoadingScreen.acceleratesLoading()
			&& !NoLoadingScreen.needsCreationFallback()
			&& screen instanceof LevelLoadingScreen loading
			&& Minecraft.getInstance().level == null) {
			screen.renderBackground(graphics, mouseX, mouseY, partialTick);
			LoadingHud.draw(new LoadingCanvas(graphics), LoadingHud.trackerOf(loading));
		} else {
			original.call(screen, graphics, mouseX, mouseY, partialTick);
		}
	}
}
