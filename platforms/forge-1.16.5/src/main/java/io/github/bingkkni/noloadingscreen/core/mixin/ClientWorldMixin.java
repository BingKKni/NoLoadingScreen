package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PromotableClientWorld;
import io.github.bingkkni.noloadingscreen.core.RetainedLightQueue;
import net.minecraft.client.multiplayer.ClientChunkProvider;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Supports retaining outgoing worlds and promoting preloaded ClientWorlds in place (1.16.5). */
@Mixin(ClientWorld.class)
public abstract class ClientWorldMixin implements RetainedLightQueue, PromotableClientWorld {
	@Shadow
	@Mutable
	@Final
	private ClientPlayNetHandler connection;

	@Shadow
	@Mutable
	@Final
	private ClientWorld.ClientWorldInfo clientLevelData;

	@Shadow
	@Final
	private ClientChunkProvider chunkSource;

	@Unique
	private boolean nls$retiredLightQueue;

	@Override
	public void nls$retireLightQueue() {
		this.nls$retiredLightQueue = true;
	}

	@Override
	public void nls$promote(
		final ClientPlayNetHandler realListener,
		final ClientWorld.ClientWorldInfo realData,
		final int effectiveChunkRadius
	) {
		this.connection = realListener;
		this.clientLevelData = realData;
		((WorldAccessor) this).nls$setLevelData(realData);
		realData.setSpawn(new net.minecraft.util.math.BlockPos(8, 64, 8), 0.0F);
		if (effectiveChunkRadius > 0) {
			this.chunkSource.updateViewRadius(effectiveChunkRadius);
		}
	}

	@Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
	private void nls$suppressRetiredParticles(
		final int posX, final int posY, final int posZ, final CallbackInfo ci
	) {
		if (this.nls$retiredLightQueue) {
			ci.cancel();
		}
	}
}
