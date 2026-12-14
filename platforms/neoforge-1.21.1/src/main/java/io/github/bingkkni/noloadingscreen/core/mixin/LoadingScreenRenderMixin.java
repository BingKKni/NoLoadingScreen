package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 1.21.1 NeoForge 替换原版地形加载界面内容并保留屏幕渲染事件。 */
@Mixin(ClientHooks.class)
public abstract class LoadingScreenRenderMixin {
	// 无活跃世界时将原版地形加载界面替换为自定义加载 HUD
	@WrapOperation(
		method = "drawScreenInternal",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/Screen;renderWithTooltip(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"
		)
	)
	private static void nls$stripMountedScreen(
		final Screen screen,
		final GuiGraphics graphics,
		final int mouseX,
		final int mouseY,
		final float partialTick,
		final Operation<Void> original
	) {
		if (NoLoadingScreen.acceleratesLoading()
			&& ScreenTransitions.isTerrainLoadingScreen(screen)
			&& Minecraft.getInstance().level == null) {
			screen.renderBackground(graphics, mouseX, mouseY, partialTick);
			LoadingHud.draw(
				new LoadingCanvas(graphics),
				screen instanceof LevelLoadingScreen loading ? LoadingHud.listenerOf(loading) : null
			);
		} else {
			original.call(screen, graphics, mouseX, mouseY, partialTick);
		}
	}
}
