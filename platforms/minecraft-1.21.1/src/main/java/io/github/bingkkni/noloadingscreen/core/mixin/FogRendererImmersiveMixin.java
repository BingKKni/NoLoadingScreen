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

/** Forces pure black clear and fog color during Stages 1-3 of 1.21.1 immersive loading. */
@Mixin(FogRenderer.class)
public abstract class FogRendererImmersiveMixin {
	@Shadow private static float fogRed;
	@Shadow private static float fogGreen;
	@Shadow private static float fogBlue;

	@Inject(method = "setupColor", at = @At("RETURN"))
	private static void nls$immersiveClearAndFogColor(
		final Camera camera,
		final float partialTicks,
		final ClientLevel level,
		final int renderDistanceChunks,
		final float bossColorModifier,
		final CallbackInfo ci
	) {
		if (ImmersiveLoading.forcesBlackClear() || ImmersiveLoading.masksBiomeSkyColor()) {
			fogRed = 0.0F;
			fogGreen = 0.0F;
			fogBlue = 0.0F;
			RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
		}
	}
}
