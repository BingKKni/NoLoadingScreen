package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.WorldImmersiveGpuSmoke;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drives the real-GPU JDK 17 client smoke test at the end of each rendered frame. */
@Mixin(Minecraft.class)
public abstract class WorldSmokeFrameMixin {
	@Inject(method = "runTick", at = @At("RETURN"))
	private void nls$afterFrame(final boolean renderLevel, final CallbackInfo ci) {
		if (!Boolean.getBoolean("nls.verify.gpuSmoke")) return;
		try {
			WorldImmersiveGpuSmoke.afterFrame((Minecraft) (Object) this);
		} catch (Throwable failure) {
			failure.printStackTrace();
			System.exit(1);
		}
	}
}
