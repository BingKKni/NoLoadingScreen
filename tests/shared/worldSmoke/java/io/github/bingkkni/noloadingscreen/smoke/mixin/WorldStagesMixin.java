package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.smoke.WorldLifecycleProbe;
import net.minecraft.server.WorldStem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = WorldPreload.class, remap = false)
public abstract class WorldStagesMixin {
	@Inject(method = "tryInstallFromWorldStem", at = @At("RETURN"))
	private static void observeInstall(final WorldStem stem, final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) WorldLifecycleProbe.preloadInstalled();
	}

	@Inject(method = "tryBeginPromotion", at = @At("RETURN"))
	private static void observeBeginPromotion(final Object loginPacket, final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) WorldLifecycleProbe.preloadPromoting();
	}

	@Inject(method = "finishPromotion", at = @At("RETURN"))
	private static void observeFinishPromotion(final CallbackInfo ci) {
		WorldLifecycleProbe.preloadPromoted();
	}
}
