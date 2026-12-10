package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coordinates play-protocol transitions, transfer HUD continuity, and outgoing packet guards (1.20.1). */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Shadow @Final private Connection connection;
	@Shadow private ClientLevel level;
	@Shadow private int serverChunkRadius;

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
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V"
		)
	)
	private void nls$applyIncomingViewDistance(
		final Minecraft minecraft, final ClientLevel incoming, final Operation<Void> original
	) {
		if (NoLoadingScreen.acceleratesLoading()) {
			minecraft.options.setServerRenderDistance(this.serverChunkRadius);
		}
		original.call(minecraft, incoming);
	}

	@WrapMethod(method = "handleLogin")
	private void nls$measureLogin(final ClientboundLoginPacket packet, final Operation<Void> original) {
		long timing = Minecraft.getInstance().isSameThread() ? LoadingWork.startTiming() : 0L;
		try {
			original.call(packet);
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.LOGIN, timing);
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
		NoLoadingScreen.onLoginStart();
	}

	@Inject(method = "handleLogin", at = @At("RETURN"))
	private void nls$loginWaitingForLevel(final ClientboundLoginPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onWaitingForNewLevel();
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
		NoLoadingScreen.onWaitingForNewLevel();
	}

	@Inject(method = "handleMovePlayer", at = @At("RETURN"))
	private void nls$followServerPosition(final ClientboundPlayerPositionPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onPlayerPositionReceived();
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
