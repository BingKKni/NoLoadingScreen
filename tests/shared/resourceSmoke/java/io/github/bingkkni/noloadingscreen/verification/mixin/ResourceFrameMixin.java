package io.github.bingkkni.noloadingscreen.verification.mixin;

import io.github.bingkkni.noloadingscreen.verification.ResourceGpuVerification;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class ResourceFrameMixin {
	@Inject(method = "runTick", at = @At("RETURN"))
	private void nls$verifyResources(final boolean advanceGameTime, final CallbackInfo ci) {
		try {
			ResourceGpuVerification.afterFrame((Minecraft) (Object) this);
		} catch (Throwable failure) {
			failure.printStackTrace();
			System.exit(1);
		}
	}
}
