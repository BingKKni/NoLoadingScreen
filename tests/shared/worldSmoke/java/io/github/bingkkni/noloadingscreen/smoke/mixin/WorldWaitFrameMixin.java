package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import io.github.bingkkni.noloadingscreen.smoke.WorldImmersiveGpuSmoke;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WaitFrame.class, remap = false)
public abstract class WorldWaitFrameMixin {
	@Inject(method = "draw", at = @At("RETURN"))
	private static void nls$captureWaitFrame(final Minecraft client, final boolean world, final CallbackInfo ci) {
		if (Boolean.getBoolean("nls.verify.worldGpu")) WorldImmersiveGpuSmoke.captureCreateLoading(client);
	}
}
