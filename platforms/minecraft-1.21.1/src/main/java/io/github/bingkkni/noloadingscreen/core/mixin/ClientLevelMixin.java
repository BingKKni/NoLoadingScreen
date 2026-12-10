package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.RetainedLightQueue;
import java.util.Deque;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin implements RetainedLightQueue {
	@Shadow @Final private Deque<Runnable> lightUpdateQueue;
	@Unique private boolean nls$retiredLightQueue;

	@Override
	public void nls$retireLightQueue() {
		this.nls$retiredLightQueue = true;
		this.lightUpdateQueue.clear();
	}

	@Inject(method = "queueLightUpdate", at = @At("HEAD"), cancellable = true)
	private void nls$discardRetiredLightTask(final Runnable task, final CallbackInfo ci) {
		if (this.nls$retiredLightQueue) ci.cancel();
	}

	@Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
	private void nls$suppressEarlyImmersiveParticles(
		final int posX, final int posY, final int posZ, final CallbackInfo ci
	) {
		if (ImmersiveLoading.suppressesAmbientParticles()) ci.cancel();
	}

	@ModifyReturnValue(method = "getSkyColor", at = @At("RETURN"))
	private Vec3 nls$maskBiomeSkyColorDuringStage3(final Vec3 original) {
		return ImmersiveLoading.masksBiomeSkyColor() ? Vec3.ZERO : original;
	}
}
