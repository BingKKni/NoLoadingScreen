package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.ForgeGpuSmokeVerification;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drives real-GPU Java 8 UI and 7-stage immersive world closed-loop verification on Forge 1.16.5. */
@Mixin(Minecraft.class)
public abstract class GpuSmokeFrameMixin {
	@Inject(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render(FJZ)V")
	)
	private void nls$beforeGpuRender(final boolean renderLevel, final CallbackInfo ci) {
		if (Boolean.getBoolean("nls.verify.gpuSmoke")) {
			ForgeGpuSmokeVerification.sampleState((Minecraft) (Object) this);
		}
	}

	@Inject(method = "runTick", at = @At("RETURN"))
	private void nls$afterGpuFrame(final boolean renderLevel, final CallbackInfo ci) {
		if (Boolean.getBoolean("nls.verify.gpuSmoke")) {
			ForgeGpuSmokeVerification.onFrame((Minecraft) (Object) this, renderLevel);
		}
	}
}
