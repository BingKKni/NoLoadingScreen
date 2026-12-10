package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coordinates play-protocol transitions, transfer HUD continuity, and outgoing message guards. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Shadow private ClientLevel level;
	@Shadow private int serverChunkRadius;
	@Shadow public abstract boolean hasClientLoaded();

	@WrapOperation(
		method = "<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/Connection;Lnet/minecraft/client/multiplayer/CommonListenerCookie;)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/ChatComponent;restoreState(Lnet/minecraft/client/gui/components/ChatComponent$State;)V"
		)
	)
	private void nls$keepLiveTransferChat(
		final ChatComponent chat, final ChatComponent.State state, final Operation<Void> original
	) {
		if (!TransferHud.retained()) original.call(chat, state);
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

	@Inject(
		method = "clearLevel",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;level:Lnet/minecraft/client/multiplayer/ClientLevel;",
			opcode = Opcodes.PUTFIELD
		)
	)
	private void nls$retireOutgoingLightQueue(final CallbackInfo ci) {
		NoLoadingScreen.retireOutgoingLightQueue(this.level);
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

	@WrapMethod(method = "sendUnattendedCommand")
	private void nls$blockClickedCommand(
		final String command, final Screen returnScreen, final Operation<Void> original
	) {
		if (!NoLoadingScreen.blockOutgoingMessage(true)) original.call(command, returnScreen);
	}

	@Inject(
		method = "<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/Connection;Lnet/minecraft/client/multiplayer/CommonListenerCookie;)V",
		at = @At("RETURN")
	)
	private void nls$configurationFinished(final CallbackInfo ci) {
		if (!PlaceholderWorld.isBuilding()) {
			NoLoadingScreen.onConfigurationFinished();
		}
	}

	@Inject(
		method = "handleConfigurationStart",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;clearClientLevel(Lnet/minecraft/client/gui/screens/Screen;)V"
		)
	)
	private void nls$configurationStarting(
		final ClientboundStartConfigurationPacket packet, final CallbackInfo ci
	) {
		NoLoadingScreen.onConfigurationStarting();
	}

	@WrapMethod(method = "handleConfigurationStart")
	private void nls$configurationStarted(
		final ClientboundStartConfigurationPacket packet, final Operation<Void> original
	) {
		original.call(packet);
		// Runs after all RETURN injections so protocol mods finish using the live channel first.
		NoLoadingScreen.onConfigurationStarted();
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
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$loginStarting(final ClientboundLoginPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onLoginStart();
	}

	@Inject(
		method = "handleRespawn",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$respawnStarting(final ClientboundRespawnPacket packet, final CallbackInfo ci) {
		LocalPlayer currentPlayer = Minecraft.getInstance().player;
		boolean dimensionChanged = currentPlayer == null
			|| packet.commonPlayerSpawnInfo().dimension() != currentPlayer.level().dimension();
		NoLoadingScreen.onRespawnStarting(dimensionChanged);
	}

	@WrapOperation(
		method = "handleBundlePacket",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"
		)
	)
	private void nls$interceptBundledSubPacket(
		final Packet<?> subPacket, final PacketListener listener, final Operation<Void> original
	) {
		if (ImmersiveLoading.interceptClientboundPacket(subPacket, listener)) {
			return;
		}
		original.call(subPacket, listener);
	}

	@Inject(method = "handleMovePlayer", at = @At("RETURN"))
	private void nls$followServerPosition(
		final ClientboundPlayerPositionPacket packet, final CallbackInfo ci
	) {
		NoLoadingScreen.onPlayerPositionReceived();
	}

	@Inject(method = "startWaitingForNewLevel", at = @At("RETURN"))
	private void nls$onWaitingForNewLevel(
		final LocalPlayer player, final ClientLevel level, final LevelLoadingScreen.Reason reason, final CallbackInfo ci
	) {
		NoLoadingScreen.onWaitingForNewLevel();
	}

	@Inject(
		method = "handleTitlesClear",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
			shift = At.Shift.AFTER
		),
		cancellable = true
	)
	private void nls$ignoreJoinTitleReset(
		final ClientboundClearTitlesPacket packet, final CallbackInfo ci
	) {
		if (packet.shouldResetTimes()
			&& !this.hasClientLoaded()
			&& NoLoadingScreen.phase() == JoinPhase.RECEIVING_CHUNKS
			&& TransferHud.consumeJoinTitleReset(Minecraft.getInstance())) {
			ci.cancel();
		}
	}
}
