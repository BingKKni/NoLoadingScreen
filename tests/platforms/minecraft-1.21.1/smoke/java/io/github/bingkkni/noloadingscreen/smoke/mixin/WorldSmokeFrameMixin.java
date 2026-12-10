package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.WorldImmersiveGpuSmoke;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class WorldSmokeFrameMixin {
	@Inject(method = "runTick", at = @At("RETURN"))
	private void nls$verifyWorldGpuFrame(final boolean advanceGameTime, final CallbackInfo ci) {
		if (!Boolean.getBoolean("nls.verify.worldGpu")) return;
		try {
			if (Boolean.getBoolean("nls.verify.edge")) {
				io.github.bingkkni.noloadingscreen.smoke.EdgeWorldAcceptance.afterFrame((Minecraft) (Object) this);
			} else {
				WorldImmersiveGpuSmoke.afterFrame((Minecraft) (Object) this);
			}
		} catch (Throwable failure) {
			failure.printStackTrace();
			Runtime.getRuntime().halt(1);
		}
	}
}
