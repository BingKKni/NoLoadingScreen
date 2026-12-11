package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PromotableClientLevel;
import io.github.bingkkni.noloadingscreen.core.RetainedLightQueue;
import java.util.Deque;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin implements RetainedLightQueue, PromotableClientLevel {
	@Shadow @Final private Deque<Runnable> lightUpdateQueue;
	@Shadow @Final @Mutable private ClientPacketListener connection;
	@Shadow @Final @Mutable private ClientLevel.ClientLevelData clientLevelData;
	@Shadow private int serverSimulationDistance;
	@Shadow @Final private ClientChunkCache chunkSource;
	@Shadow @Final @Mutable private EnvironmentAttributeSystem environmentAttributes;
	@Unique private boolean nls$retiredLightQueue;

	@Shadow
	private EnvironmentAttributeSystem.Builder addEnvironmentAttributeLayers(
		final EnvironmentAttributeSystem.Builder builder
	) {
		throw new AssertionError();
	}

	@Override
	public void nls$promote(
		final ClientPacketListener realConnection,
		final ClientLevel.ClientLevelData incomingLevelData,
		final int effectiveChunkRadius,
		final int simDist
	) {
		this.connection = realConnection;
		this.clientLevelData = incomingLevelData;
		this.serverSimulationDistance = simDist;
		LevelAccessor base = (LevelAccessor) this;
		base.nls$setLevelData(incomingLevelData);
		RegistryAccess realRegistries = realConnection.registryAccess();
		base.nls$setRegistryAccess(realRegistries);
		base.nls$setDamageSources(new DamageSources(realRegistries));
		base.nls$setPalettedContainerFactory(PalettedContainerFactory.create(realRegistries));
		this.environmentAttributes = this.addEnvironmentAttributeLayers(EnvironmentAttributeSystem.builder()).build();
		((ClientLevel) (Object) this).updateSkyBrightness();
		if (effectiveChunkRadius > 0) {
			this.chunkSource.updateViewRadius(effectiveChunkRadius);
		}
	}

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

	@Inject(method = "playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V", at = @At("HEAD"))
	private void nls$recordSaveSound(final CallbackInfo ci) {
		io.github.bingkkni.noloadingscreen.core.ClientDiagnostics.count("sounds");
	}

	@Inject(method = "queueLightUpdate", at = @At("HEAD"), cancellable = true)
	private void nls$discardRetiredLightTask(final Runnable task, final CallbackInfo ci) {
		if (this.nls$retiredLightQueue) ci.cancel();
	}
}
