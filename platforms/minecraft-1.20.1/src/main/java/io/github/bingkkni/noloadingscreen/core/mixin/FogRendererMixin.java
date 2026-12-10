package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forces pure black clear and fog color during Stages 1-3 of singleplayer immersive loading. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Shadow private static float fogRed;
	@Shadow private static float fogGreen;
	@Shadow private static float fogBlue;

	@Inject(method = "setupColor", at = @At("TAIL"))
	private static void nls$immersiveBlackClearColor(
		final Camera camera,
		final float partialTick,
		final ClientLevel level,
		final int renderDistanceChunks,
		final float bossColorModifier,
		final CallbackInfo ci
	) {
		if (ImmersiveLoading.forcesBlackClear()) {
			fogRed = 0.0F;
			fogGreen = 0.0F;
			fogBlue = 0.0F;
			RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
		}
	}
}
