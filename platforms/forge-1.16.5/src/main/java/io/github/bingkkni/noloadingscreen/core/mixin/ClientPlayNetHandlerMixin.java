package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import net.minecraft.block.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.network.play.server.SChunkDataPacket;
import net.minecraft.network.play.server.SJoinGamePacket;
import net.minecraft.network.play.server.SPlayerPositionLookPacket;
import net.minecraft.network.play.server.SRespawnPacket;
import net.minecraft.network.play.server.STitlePacket;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coordinates 1.16.5 play-protocol transitions, immersive chunk block-entity gating, and title transfer continuity. */
@Mixin(ClientPlayNetHandler.class)
public abstract class ClientPlayNetHandlerMixin {
	@Shadow private Minecraft minecraft;
	@Shadow private ClientWorld level;
	@Unique private long nls$loginTiming;

	@Inject(method = "cleanup", at = @At("HEAD"))
	private void nls$retireOutgoingLightQueue(final CallbackInfo ci) {
		NoLoadingScreen.retireOutgoingLightQueue(this.level);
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
		this.nls$loginTiming = LoadingWork.startTiming();
		NoLoadingScreen.onLoginStart();
	}

	@Inject(method = "handleLogin", at = @At("RETURN"))
	private void nls$loginFinished(final SJoinGamePacket packet, final CallbackInfo ci) {
		try {
			NoLoadingScreen.onWaitingForNewLevel();
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.LOGIN, this.nls$loginTiming);
			this.nls$loginTiming = 0L;
		}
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

	@Inject(method = "handleMovePlayer", at = @At("RETURN"))
	private void nls$followServerPosition(final SPlayerPositionLookPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onPlayerPositionReceived();
	}

	@Redirect(
		method = "handleLevelChunk",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/tileentity/TileEntity;handleUpdateTag(Lnet/minecraft/block/BlockState;Lnet/minecraft/nbt/CompoundNBT;)V",
			remap = false
		)
	)
	private void nls$gateImmersiveChunkBlockEntities(
		final TileEntity blockEntity, final BlockState state, final CompoundNBT tag
	) {
		if (ImmersiveLoading.suppressesChunkBlockEntities()) return;
		if (ImmersiveLoading.shouldSkipDecoratedBlockEntity(blockEntity.getBlockPos())) return;
		blockEntity.handleUpdateTag(state, tag);
	}

	@Redirect(
		method = "handleLevelChunk",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/world/ClientWorld;setSectionDirtyWithNeighbors(III)V"
		)
	)
	private void nls$skipAirShellMeshDirty(
		final ClientWorld world, final int sectionX, final int sectionY, final int sectionZ
	) {
		if (ImmersiveLoading.suppressesChunkBlockEntities()) return;
		world.setSectionDirtyWithNeighbors(sectionX, sectionY, sectionZ);
	}

	@Inject(method = "handleLevelChunk", at = @At("RETURN"))
	private void nls$afterChunkHandled(final SChunkDataPacket packet, final CallbackInfo ci) {
		if (NoLoadingScreen.isLoading()) {
			NoLoadingScreen.tickPlaceholder();
		}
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
