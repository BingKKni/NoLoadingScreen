package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.LightmapTarget;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.3's render() takes no clock: everything it draws was extracted with the one given here. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin implements LightmapTarget {
	@Shadow @Final private LightmapRenderStateExtractor lightmapRenderStateExtractor;

	@Override
	public void nls$tickLightmap() {
		if (this.lightmapRenderStateExtractor != null) {
			this.lightmapRenderStateExtractor.tick();
		}
	}
	@ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true)
	private DeltaTracker nls$preparePlaceholderCamera(final DeltaTracker deltaTracker) {
		NoLoadingScreen.beforePlayerRender();
		return PlaceholderWorld.prepareRender(deltaTracker);
	}

	@Inject(method = "update", at = @At("RETURN"))
	private void nls$refreshEnvironment(final DeltaTracker deltaTracker, final CallbackInfo ci) {
		PlaceholderWorld.refreshEnvironment();
		WorldPreload.refreshPromotedEnvironment(Minecraft.getInstance());
	}

	@ModifyVariable(method = "extract", at = @At("HEAD"), argsOnly = true)
	private DeltaTracker nls$freezePlaceholderScene(final DeltaTracker deltaTracker) {
		return PlaceholderWorld.renderDelta(deltaTracker);
	}
}
