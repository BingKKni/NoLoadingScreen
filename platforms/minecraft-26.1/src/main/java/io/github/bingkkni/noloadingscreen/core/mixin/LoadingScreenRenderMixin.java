package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 26.1 已挂载加载界面兜底替换，移至 GameRenderer.extractGui 执行。 */
@Mixin(GameRenderer.class)
public abstract class LoadingScreenRenderMixin {
	// 无世界且挂载 LevelLoadingScreen 时替换为仅背景加精简加载 HUD
	@WrapOperation(method = "extractGui", at = @At(value = "INVOKE", target =
		"Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"), require = 0)
	private void nls$stripMountedScreen(final Screen screen, final GuiGraphicsExtractor graphics,
		final int mouseX, final int mouseY, final float partialTick, final Operation<Void> original) {
		if (NoLoadingScreen.acceleratesLoading() && screen instanceof LevelLoadingScreen loading && Minecraft.getInstance().level == null) {
			screen.extractBackground(graphics, mouseX, mouseY, partialTick);
			LoadingHud.draw(new LoadingCanvas(graphics), LoadingHud.trackerOf(loading));
		} else original.call(screen, graphics, mouseX, mouseY, partialTick);
	}
}
