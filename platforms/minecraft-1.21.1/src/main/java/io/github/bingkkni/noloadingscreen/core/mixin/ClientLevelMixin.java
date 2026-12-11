package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PromotableClientLevel;
import io.github.bingkkni.noloadingscreen.core.RetainedLightQueue;
import java.util.Deque;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.damagesource.DamageSources;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Supports retiring placeholder light work and promoting preloaded ClientLevels in place (1.21.1).
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin implements RetainedLightQueue, PromotableClientLevel {
	@Shadow
	@Final
	private Deque<Runnable> lightUpdateQueue;

	@Shadow
	@Mutable
	@Final
	private ClientPacketListener connection;

	@Shadow
	@Mutable
	@Final
	private ClientLevel.ClientLevelData clientLevelData;

	@Shadow
	private int serverSimulationDistance;

	@Shadow
	@Final
	private ClientChunkCache chunkSource;

	@Unique
	private boolean nls$retiredLightQueue;

	@Override
	public void nls$flushLightQueue() {
		if (this.nls$retiredLightQueue) {
			this.lightUpdateQueue.clear();
			return;
		}
		Runnable task;
		while ((task = this.lightUpdateQueue.poll()) != null) {
			task.run();
		}
	}

	@Override
	public void nls$retireLightQueue() {
		this.nls$retiredLightQueue = true;
		this.lightUpdateQueue.clear();
	}

	@Override
	public void nls$promote(
		final ClientPacketListener realListener,
		final ClientLevel.ClientLevelData realData,
		final int effectiveChunkRadius,
		final int realSimDistance
	) {
		this.connection = realListener;
		this.clientLevelData = realData;
		this.serverSimulationDistance = realSimDistance;
		RegistryAccess registries = realListener.registryAccess();
		LevelAccessor levelAccessor = (LevelAccessor) this;
		levelAccessor.nls$setLevelData(realData);
		realData.setSpawn(new net.minecraft.core.BlockPos(8, 64, 8), 0.0F);
		levelAccessor.nls$setRegistryAccess(registries);
		levelAccessor.nls$setDamageSources(new DamageSources(registries));
		if (effectiveChunkRadius > 0) {
			this.chunkSource.updateViewRadius(effectiveChunkRadius);
		}
	}

	@Inject(method = "playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V", at = @At("HEAD"))
	private void nls$recordSaveSound(final CallbackInfo ci) {
		io.github.bingkkni.noloadingscreen.core.ClientDiagnostics.count("sounds");
	}

	@Inject(method = "queueLightUpdate", at = @At("HEAD"), cancellable = true)
	private void nls$ignoreRetiredLightUpdate(final Runnable update, final CallbackInfo ci) {
		if (this.nls$retiredLightQueue) {
			ci.cancel();
		}
	}
}
