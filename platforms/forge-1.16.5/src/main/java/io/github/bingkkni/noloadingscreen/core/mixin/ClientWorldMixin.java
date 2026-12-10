package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.RetainedLightQueue;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.vector.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientWorld.class)
public abstract class ClientWorldMixin implements RetainedLightQueue {
	@Unique private boolean nls$retiredLightQueue;

	@Override
	public void nls$retireLightQueue() {
		this.nls$retiredLightQueue = true;
	}

	@Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
	private void nls$suppressEarlyImmersiveParticles(
		final int posX, final int posY, final int posZ, final CallbackInfo ci
	) {
		if (this.nls$retiredLightQueue || ImmersiveLoading.suppressesAmbientParticles()) {
			ci.cancel();
		}
	}

	@Inject(method = "getSkyColor", at = @At("HEAD"), cancellable = true)
	private void nls$maskEarlyImmersiveSkyDisc(
		final BlockPos cameraPos, final float partialTicks, final CallbackInfoReturnable<Vector3d> cir
	) {
		if (ImmersiveLoading.masksBiomeSkyColor()) {
			cir.setReturnValue(Vector3d.ZERO);
		}
	}
}
