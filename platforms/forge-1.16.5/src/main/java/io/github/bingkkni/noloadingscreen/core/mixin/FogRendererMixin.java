package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Enforces pure black clear and fog color during Immersive Mode Stages 1-3 (1.16.5). */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Shadow private static float fogRed;
	@Shadow private static float fogGreen;
	@Shadow private static float fogBlue;

	@Inject(method = "setupColor", at = @At("HEAD"), cancellable = true)
	private static void nls$immersiveBlackClear(
		final ActiveRenderInfo camera,
		final float partialTicks,
		final ClientWorld level,
		final int renderDistance,
		final float darkenWorldAmount,
		final CallbackInfo ci
	) {
		if (ImmersiveLoading.forcesBlackClear()) {
			fogRed = 0.0F;
			fogGreen = 0.0F;
			fogBlue = 0.0F;
			RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
			ci.cancel();
		}
	}
}
