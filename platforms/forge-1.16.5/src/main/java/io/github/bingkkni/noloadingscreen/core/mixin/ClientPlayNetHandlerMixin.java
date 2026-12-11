package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.multiplayer.ClientChunkProvider;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.play.server.SChunkDataPacket;
import net.minecraft.network.play.server.SEntityPropertiesPacket;
import net.minecraft.network.play.server.SJoinGamePacket;
import net.minecraft.network.play.server.SPlayerPositionLookPacket;
import net.minecraft.network.play.server.SRespawnPacket;
import net.minecraft.network.play.server.STitlePacket;
import net.minecraft.network.play.server.SUnloadChunkPacket;
import net.minecraft.util.RegistryKey;
import net.minecraft.world.DimensionType;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coordinates 1.16.5 play-protocol transitions, preload level promotion, and title transfer continuity. */
@Mixin(ClientPlayNetHandler.class)
public abstract class ClientPlayNetHandlerMixin implements PreloadLevelTarget {
	@Shadow private Minecraft minecraft;
	@Shadow private ClientWorld level;
	@Shadow private int serverChunkRadius;

	@Override
	public void nls$bindLevel(final ClientWorld level) {
		this.level = level;
	}

	@Inject(method = "cleanup", at = @At("HEAD"))
	private void nls$retireOutgoingLightQueue(final CallbackInfo ci) {
		NoLoadingScreen.retireOutgoingLightQueue(this.level);
	}

	@WrapOperation(
		method = "handleLogin",
		at = @At(
			value = "NEW",
			target = "(Lnet/minecraft/client/network/play/ClientPlayNetHandler;Lnet/minecraft/client/world/ClientWorld$ClientWorldInfo;Lnet/minecraft/util/RegistryKey;Lnet/minecraft/world/DimensionType;ILjava/util/function/Supplier;Lnet/minecraft/client/renderer/WorldRenderer;ZJ)Lnet/minecraft/client/world/ClientWorld;"
		)
	)
	private ClientWorld nls$promotePreloadedLevel(
		final ClientPlayNetHandler listener,
		final ClientWorld.ClientWorldInfo levelData,
		final RegistryKey<World> dimension,
		final DimensionType dimensionType,
		final int chunkRadius,
		final Supplier<?> profiler,
		final WorldRenderer levelRenderer,
		final boolean isDebug,
		final long biomeZoomSeed,
		final Operation<ClientWorld> original
	) {
		if (WorldPreload.hasPendingPromotion()) {
			return WorldPreload.consumePromotedLevel(listener, levelData, this.serverChunkRadius);
		}
		return original.call(
			listener,
			levelData,
			dimension,
			dimensionType,
			Integer.valueOf(chunkRadius),
			profiler,
			levelRenderer,
			Boolean.valueOf(isDebug),
			Long.valueOf(biomeZoomSeed)
		);
	}

	@WrapOperation(
		method = "handleSetChunkCacheRadius",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientChunkProvider;updateViewRadius(I)V"
		)
	)
	private void nls$keepPromotedRenderDistance(
		final ClientChunkProvider chunkSource, final int radius, final Operation<Void> original
	) {
		int effective = WorldPreload.isPromotingLevel(this.level) || WorldPreload.keepsPromotedRenderDistance()
			? Math.max(radius, WorldPreloadPlatform.renderDistance(this.minecraft))
			: radius;
		original.call(chunkSource, Integer.valueOf(effective));
	}

	@WrapMethod(method = "handleLogin")
	private void nls$measureLogin(final SJoinGamePacket packet, final Operation<Void> original) {
		final ClientPlayNetHandler self = (ClientPlayNetHandler) (Object) this;
		boolean onClientThread = this.minecraft != null && this.minecraft.isSameThread();
		long timing = onClientThread ? LoadingWork.startTiming() : 0L;
		try {
			original.call(packet);
			if (onClientThread && this.level != null) {
				WorldPreload.applyPromotedClientState(this.minecraft.player);
				WorldPreload.seedRealLevel(this.minecraft, self, this.level, this.serverChunkRadius);
			}
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.LOGIN, timing);
			if (onClientThread) {
				WorldPreload.finishPromotion();
			}
		}
	}

	@Inject(
		method = "handleLogin",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/PacketThreadUtil;ensureRunningOnSameThread(Lnet/minecraft/network/IPacket;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/concurrent/ThreadTaskExecutor;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$loginStarting(final SJoinGamePacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onLoginStart(packet);
	}

	@Inject(method = "handleLogin", at = @At("RETURN"))
	private void nls$loginFinished(final SJoinGamePacket packet, final CallbackInfo ci) {
		WorldPreload.applyPromotedClientState(this.minecraft.player);
		NoLoadingScreen.onWaitingForNewLevel();
	}

	@Inject(
		method = "handleRespawn",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/PacketThreadUtil;ensureRunningOnSameThread(Lnet/minecraft/network/IPacket;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/concurrent/ThreadTaskExecutor;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$respawnStarting(final SRespawnPacket packet, final CallbackInfo ci) {
		ClientPlayerEntity currentPlayer = this.minecraft.player;
		boolean dimensionChanged = currentPlayer == null
			|| currentPlayer.level == null
			|| packet.getDimension() != currentPlayer.level.dimension();
		NoLoadingScreen.onRespawnStarting(dimensionChanged);
	}

	@Inject(method = "handleRespawn", at = @At("RETURN"))
	private void nls$respawnFinished(final SRespawnPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onWaitingForNewLevel();
	}

	@WrapMethod(method = "handleMovePlayer")
	private void nls$followServerPosition(
		final SPlayerPositionLookPacket packet, final Operation<Void> original
	) {
		if (this.minecraft == null || !this.minecraft.isSameThread()) {
			original.call(packet);
			return;
		}
		WorldPreload.preserveAcrossInitialTeleport(
			this.minecraft.player,
			packet.getX(),
			packet.getY(),
			packet.getZ(),
			new Runnable() {
				@Override
				public void run() {
					original.call(packet);
				}
			}
		);
		NoLoadingScreen.onPlayerPositionReceived();
	}

	@Inject(method = "handleUpdateAttributes", at = @At("RETURN"))
	private void nls$preserveSprintAcrossAttributes(
		final SEntityPropertiesPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onUpdateAttributes(this.minecraft.player);
	}

	@Inject(method = "handleLevelChunk", at = @At("RETURN"))
	private void nls$afterChunkHandled(final SChunkDataPacket packet, final CallbackInfo ci) {
		if (WorldPreload.isInjectingPacket()) return;
		WorldPreload.onAuthoritativeChunk(packet.getX(), packet.getZ());
		if (NoLoadingScreen.isLoading()) {
			NoLoadingScreen.tickPlaceholder();
		}
	}

	@Inject(method = "handleForgetLevelChunk", at = @At("RETURN"))
	private void nls$afterChunkUnloaded(final SUnloadChunkPacket packet, final CallbackInfo ci) {
		WorldPreload.onAuthoritativeChunk(packet.getX(), packet.getZ());
	}

	@Inject(
		method = "handleSetTitles",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/PacketThreadUtil;ensureRunningOnSameThread(Lnet/minecraft/network/IPacket;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/concurrent/ThreadTaskExecutor;)V",
			shift = At.Shift.AFTER
		),
		cancellable = true
	)
	private void nls$ignoreJoinTitleReset(final STitlePacket packet, final CallbackInfo ci) {
		if (packet.getType() == STitlePacket.Type.RESET
			&& NoLoadingScreen.phase() == JoinPhase.RECEIVING_CHUNKS
			&& TransferHud.consumeJoinTitleReset(this.minecraft)) {
			ci.cancel();
		}
	}
}
