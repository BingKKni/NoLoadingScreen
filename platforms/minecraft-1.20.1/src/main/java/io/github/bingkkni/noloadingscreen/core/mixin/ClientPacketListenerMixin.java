package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
import io.github.bingkkni.noloadingscreen.core.LoadingScenario;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.Holder;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coordinates play-protocol transitions, transfer HUD continuity, and preload level promotion (1.20.1). */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin implements PreloadLevelTarget {
	@Shadow @Final private Connection connection;
	@Shadow private ClientLevel level;
	@Shadow private int serverChunkRadius;
	@Shadow private int serverSimulationDistance;

	@Override
	public void nls$bindLevel(final ClientLevel level) {
		this.level = level;
	}

	@Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
	private void nls$ignoreOfflinePlaceholderDisconnect(final Component reason, final CallbackInfo ci) {
		if (this.connection instanceof PlaceholderConnection) {
			ci.cancel();
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void nls$retireOutgoingLightQueue(final CallbackInfo ci) {
		NoLoadingScreen.retireOutgoingLightQueue(this.level);
	}

	@WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;)V")
	private void nls$guardOutgoingPackets(final Packet<?> packet, final Operation<Void> original) {
		if (NoLoadingScreen.blocksPrematureMovementPacket(packet)) {
			return;
		}
		boolean command = packet instanceof ServerboundChatCommandPacket;
		if ((command || packet instanceof ServerboundChatPacket)
			&& NoLoadingScreen.blockOutgoingMessage(command)) {
			return;
		}
		original.call(packet);
	}

	@WrapMethod(method = "sendChat")
	private void nls$blockChatPacket(final String message, final Operation<Void> original) {
		if (!NoLoadingScreen.blockOutgoingMessage(false)) original.call(message);
	}

	@WrapMethod(method = "sendCommand")
	private void nls$blockCommandPacket(final String command, final Operation<Void> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return;
		original.call(command);
	}

	@WrapMethod(method = "sendUnsignedCommand")
	private boolean nls$blockUnsignedCommandPacket(final String command, final Operation<Boolean> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return false;
		return original.call(command).booleanValue();
	}

	@WrapOperation(
		method = "handleLogin",
		at = @At(
			value = "NEW",
			target = "(Lnet/minecraft/client/multiplayer/ClientPacketListener;Lnet/minecraft/client/multiplayer/ClientLevel$ClientLevelData;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/core/Holder;IILjava/util/function/Supplier;Lnet/minecraft/client/renderer/LevelRenderer;ZJ)Lnet/minecraft/client/multiplayer/ClientLevel;"
		)
	)
	private ClientLevel nls$promotePreloadedLevel(
		final ClientPacketListener listener,
		final ClientLevel.ClientLevelData levelData,
		final ResourceKey<Level> dimension,
		final Holder<DimensionType> dimensionType,
		final int chunkRadius,
		final int simulationDistance,
		final Supplier<?> profiler,
		final LevelRenderer levelRenderer,
		final boolean isDebug,
		final long biomeZoomSeed,
		final Operation<ClientLevel> original
	) {
		if (WorldPreload.hasPendingPromotion()) {
			return WorldPreload.consumePromotedLevel(listener, levelData, this.serverChunkRadius, this.serverSimulationDistance);
		}
		return original.call(
			listener,
			levelData,
			dimension,
			dimensionType,
			Integer.valueOf(chunkRadius),
			Integer.valueOf(simulationDistance),
			profiler,
			levelRenderer,
			Boolean.valueOf(isDebug),
			Long.valueOf(biomeZoomSeed)
		);
	}

	@WrapOperation(
		method = "handleLogin",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V"
		)
	)
	private void nls$applyIncomingViewDistance(
		final Minecraft minecraft, final ClientLevel incoming, final Operation<Void> original
	) {
		if (WorldPreload.isPromotingLevel(incoming)) {
			minecraft.options.setServerRenderDistance(Math.max(this.serverChunkRadius, WorldPreloadPlatform.renderDistance(minecraft)));
		} else if (NoLoadingScreen.acceleratesLoading()) {
			minecraft.options.setServerRenderDistance(this.serverChunkRadius);
		}
		original.call(minecraft, incoming);
		LocalPlayer player = minecraft.player;
		if (NoLoadingScreen.scenario() == LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD
			&& NoLoadingScreen.acceleratesLoading() && minecraft.level == incoming
			&& player != null && LevelAccess.entityLevel(player) != incoming) {
			// Let vanilla create a player for the incoming level.
			minecraft.player = null;
		}
	}

	@WrapOperation(
		method = {"handleLogin", "handleSetChunkCacheRadius"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;setServerRenderDistance(I)V")
	)
	private void nls$keepPromotedRenderDistance(final Options options, final int radius, final Operation<Void> original) {
		int effective = WorldPreload.isPromotingLevel(this.level) || WorldPreload.keepsPromotedRenderDistance()
			? Math.max(radius, WorldPreloadPlatform.renderDistance(Minecraft.getInstance())) : radius;
		if (ClientDiagnostics.ENABLED) {
			ClientDiagnostics.changed("view-distance", "requested=" + radius + " effective=" + effective
				+ " configured=" + WorldPreloadPlatform.renderDistance(Minecraft.getInstance())
				+ " promoted=" + WorldPreload.isPromotedSession());
		}
		original.call(options, effective);
	}

	@WrapMethod(method = "handleLogin")
	private void nls$measureLogin(final ClientboundLoginPacket packet, final Operation<Void> original) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean onClientThread = minecraft != null && minecraft.isSameThread();
		long timing = onClientThread ? LoadingWork.startTiming() : 0L;
		try {
			original.call(packet);
			if (onClientThread && this.level != null) {
				WorldPreload.applyPromotedClientState(minecraft.player);
				WorldPreload.seedRealLevel(minecraft, (ClientPacketListener) (Object) this, this.level, this.serverChunkRadius);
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
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$loginStarting(final ClientboundLoginPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onLoginStart(packet);
	}

	@Inject(method = "handleLogin", at = @At("RETURN"))
	private void nls$loginWaitingForLevel(final ClientboundLoginPacket packet, final CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		WorldPreload.applyPromotedClientState(player);
		NoLoadingScreen.onWaitingForNewLevel(player, this.level);
	}

	@Inject(
		method = "handleRespawn",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$respawnStarting(final ClientboundRespawnPacket packet, final CallbackInfo ci) {
		LocalPlayer currentPlayer = Minecraft.getInstance().player;
		boolean dimensionChanged = currentPlayer == null
			|| packet.getDimension() != LevelAccess.entityLevel(currentPlayer).dimension();
		NoLoadingScreen.onRespawnStarting(dimensionChanged);
	}

	@Inject(method = "handleRespawn", at = @At("RETURN"))
	private void nls$respawnWaitingForLevel(final ClientboundRespawnPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onWaitingForNewLevel(Minecraft.getInstance().player, this.level);
	}

	@WrapMethod(method = "handleMovePlayer")
	private void nls$followServerPosition(
		final ClientboundPlayerPositionPacket packet, final Operation<Void> original
	) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || !minecraft.isSameThread()) {
			original.call(packet);
			return;
		}
		LocalPlayer player = minecraft.player;
		ClientLevel level = this.level;
		WorldPreload.preserveAcrossInitialTeleport(
			player,
			packet.getX(),
			packet.getY(),
			packet.getZ(),
			() -> original.call(packet)
		);
		if (player != null && player.connection == (Object) this && this.level == level) {
			NoLoadingScreen.onPlayerPositionReceived(player, level);
		}
	}

	@Inject(method = "handleUpdateAttributes", at = @At("RETURN"))
	private void nls$preserveSprintAcrossAttributes(
		final ClientboundUpdateAttributesPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onUpdateAttributes(Minecraft.getInstance().player);
	}

	@Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
	private void nls$markAuthoritativeChunkLoaded(
		final ClientboundLevelChunkWithLightPacket packet, final CallbackInfo ci
	) {
		if (!WorldPreload.isInjectingPacket()) {
			WorldPreload.onAuthoritativeChunk(packet.getX(), packet.getZ());
			NoLoadingScreen.onChunkReceived(this.level);
		}
	}

	@Inject(method = "handleForgetLevelChunk", at = @At("RETURN"))
	private void nls$markAuthoritativeChunkUnloaded(
		final ClientboundForgetLevelChunkPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onAuthoritativeChunk(packet.getX(), packet.getZ());
	}

	@Inject(
		method = "handleTitlesClear",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
			shift = At.Shift.AFTER
		),
		cancellable = true
	)
	private void nls$ignoreJoinTitleReset(final ClientboundClearTitlesPacket packet, final CallbackInfo ci) {
		if (packet.shouldResetTimes()
			&& NoLoadingScreen.phase() == JoinPhase.RECEIVING_CHUNKS
			&& TransferHud.consumeJoinTitleReset(Minecraft.getInstance())) {
			ci.cancel();
		}
	}
}
