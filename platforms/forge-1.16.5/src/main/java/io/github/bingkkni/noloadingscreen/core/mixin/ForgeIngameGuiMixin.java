package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.matrix.MatrixStack;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.DownloadTerrainScreen;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraftforge.client.gui.ForgeIngameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the optional loading status/progress overlay on Forge's IngameGui subclass (1.16.5). */
@Mixin(ForgeIngameGui.class)
public abstract class ForgeIngameGuiMixin {
	@Inject(method = "render", at = @At("RETURN"))
	private void nls$drawForgeHudOverlay(
		final MatrixStack poseStack, final float partialTicks, final CallbackInfo ci
	) {
		Minecraft mc = Minecraft.getInstance();
		if (ClientUi.screen(mc) instanceof WorldLoadProgressScreen
			|| ClientUi.screen(mc) instanceof DownloadTerrainScreen) {
			return;
		}
		if (NoLoadingScreen.shouldDrawOverlay()) {
			LoadingHud.draw(
				poseStack,
				mc.getWindow().getGuiScaledWidth(),
				mc.getWindow().getGuiScaledHeight(),
				NoLoadingScreen.overlayTracker()
			);
		}
	}
}
