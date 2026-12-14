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

/** 协调 1.20.1 游玩协议交接、转场 HUD 连续性与预载世界晋升。 */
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

	// 忽略占位离线连接触发的断线提示
	@Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
	private void nls$ignoreOfflinePlaceholderDisconnect(final Component reason, final CallbackInfo ci) {
		if (this.connection instanceof PlaceholderConnection) {
			ci.cancel();
		}
	}

	// 关闭监听器前退让旧世界遗留光照队列
	@Inject(method = "close", at = @At("HEAD"))
	private void nls$retireOutgoingLightQueue(final CallbackInfo ci) {
		NoLoadingScreen.retireOutgoingLightQueue(this.level);
	}

	// 拦截未就绪移动包与加载期外发聊天/指令包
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

	// 加载期拦截 sendChat 外发聊天
	@WrapMethod(method = "sendChat")
	private void nls$blockChatPacket(final String message, final Operation<Void> original) {
		if (!NoLoadingScreen.blockOutgoingMessage(false)) original.call(message);
	}

	// 拦截 sendCommand，优先本地执行 /nls 指令
	@WrapMethod(method = "sendCommand")
	private void nls$blockCommandPacket(final String command, final Operation<Void> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return;
		original.call(command);
	}

	// 拦截 sendUnsignedCommand，优先本地执行 /nls 指令
	@WrapMethod(method = "sendUnsignedCommand")
	private boolean nls$blockUnsignedCommandPacket(final String command, final Operation<Boolean> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return false;
		return original.call(command);
	}

	// 存在预载世界时直接晋升复用，跳过新建 ClientLevel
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
			chunkRadius,
			simulationDistance,
			profiler,
			levelRenderer,
			isDebug,
			biomeZoomSeed
		);
	}

	// 切换真实世界前同步服务端视距，并清空多人切图残留的旧玩家引用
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
			// 清空旧世界玩家，由原版为新世界重建 LocalPlayer
			minecraft.player = null;
		}
	}

	// 防止登录或视距包将晋升中的视距缩回过小值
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

	// 统计登录耗时、灌入预载区块并在结束后收尾晋升状态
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
			// 无论成功或异常都结束计时并清理晋升态
			LoadingWork.endTiming(LoadingWork.Stage.LOGIN, timing);
			if (onClientThread) {
				WorldPreload.finishPromotion();
			}
		}
	}

	// 登录包切到主线程后通知进入登录阶段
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

	// 登录完成后应用晋升玩家状态并转入等区块阶段
	@Inject(method = "handleLogin", at = @At("RETURN"))
	private void nls$loginWaitingForLevel(final ClientboundLoginPacket packet, final CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		WorldPreload.applyPromotedClientState(player);
		NoLoadingScreen.onWaitingForNewLevel(player, this.level);
	}

	// 重生包切到主线程后通知是否跨维度切换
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

	// 重生完成后转入等新世界区块阶段
	@Inject(method = "handleRespawn", at = @At("RETURN"))
	private void nls$respawnWaitingForLevel(final ClientboundRespawnPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onWaitingForNewLevel(Minecraft.getInstance().player, this.level);
	}

	// 首次同步玩家坐标时保留预载视角与提前位移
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

	// 属性同步后保持预载期间的疾跑状态
	@Inject(method = "handleUpdateAttributes", at = @At("RETURN"))
	private void nls$preserveSprintAcrossAttributes(
		final ClientboundUpdateAttributesPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onUpdateAttributes(Minecraft.getInstance().player);
	}

	// 记录服务端权威区块已到达并通知区块就绪检查，排除本地注入包
	@Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
	private void nls$markAuthoritativeChunkLoaded(
		final ClientboundLevelChunkWithLightPacket packet, final CallbackInfo ci
	) {
		if (!WorldPreload.isInjectingPacket()) {
			WorldPreload.onAuthoritativeChunk(packet.getX(), packet.getZ());
			NoLoadingScreen.onChunkReceived(this.level);
		}
	}

	// 记录服务端权威区块卸载
	@Inject(method = "handleForgetLevelChunk", at = @At("RETURN"))
	private void nls$markAuthoritativeChunkUnloaded(
		final ClientboundForgetLevelChunkPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onAuthoritativeChunk(packet.getX(), packet.getZ());
	}

	// 接收区块阶段忽略服务端重置标题时间包以保留转场标题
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
