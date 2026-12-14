package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.platform.PreloadChunkTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.1 游戏阶段协议协调：跨服 HUD 延续、预加载世界晋升与数据包桥接。 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin implements PreloadLevelTarget, PreloadChunkTarget {
	@Shadow private ClientLevel level;
	@Shadow private int serverChunkRadius;
	@Shadow public abstract boolean hasClientLoaded();

	// 直接绑定晋升后的 ClientLevel 实例
	@Override
	public void nls$bindLevel(final ClientLevel level) {
		this.level = level;
	}

	@Shadow protected abstract void updateLevelChunk(int x, int z, ClientboundLevelChunkPacketData data);
	@Shadow protected abstract void applyLightData(int x, int z, ClientboundLightUpdatePacketData data, boolean dirty);
	@Shadow protected abstract void enableChunkLight(LevelChunk chunk, int x, int z);

	// 写入预加载区块数据并入队光照更新以触发渲染就绪
	@Override
	public void nls$installPreloadChunk(final ClientboundLevelChunkWithLightPacket packet) {
		int x = packet.getX();
		int z = packet.getZ();
		this.updateLevelChunk(x, z, packet.getChunkData());
		var light = packet.getLightData();
		this.level.queueLightUpdate(() -> {
			this.applyLightData(x, z, light, false);
			LevelChunk chunk = this.level.getChunkSource().getChunk(x, z, false);
			if (chunk == null) return;
			this.enableChunkLight(chunk, x, z);
			Minecraft.getInstance().levelRenderer.onChunkReadyToRender(chunk.getPos());
		});
	}

	// 跨服保留 HUD 时跳过聊天记录快照覆写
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

	// 存在待晋升预加载世界时复用其实例，替代新建 ClientLevel
	@WrapOperation(
		method = "handleLogin",
		at = @At(
			value = "NEW",
			target = "(Lnet/minecraft/client/multiplayer/ClientPacketListener;Lnet/minecraft/client/multiplayer/ClientLevel$ClientLevelData;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/core/Holder;IILnet/minecraft/client/renderer/LevelRenderer;ZJI)Lnet/minecraft/client/multiplayer/ClientLevel;"
		)
	)
	private ClientLevel nls$reusePromotedLevel(
		final ClientPacketListener listener,
		final ClientLevel.ClientLevelData levelData,
		final ResourceKey<Level> dimension,
		final Holder<DimensionType> dimensionType,
		final int chunkRadius,
		final int simulationDistance,
		final LevelRenderer levelRenderer,
		final boolean isDebug,
		final long biomeZoomSeed,
		final int seaLevel,
		final Operation<ClientLevel> original
	) {
		if (WorldPreload.hasPendingPromotion()) {
			return WorldPreload.consumePromotedLevel(listener, levelData, chunkRadius, simulationDistance);
		}
		return original.call(
			listener, levelData, dimension, dimensionType, chunkRadius, simulationDistance,
			levelRenderer, isDebug, biomeZoomSeed, seaLevel
		);
	}

	// 挂载新世界前先同步服务端视距，晋升态不低于客户端视距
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
			int radius = WorldPreload.isPromotingLevel(incoming)
				? Math.max(this.serverChunkRadius, minecraft.options.renderDistance().get())
				: this.serverChunkRadius;
			minecraft.options.setServerRenderDistance(radius);
		}
		original.call(minecraft, incoming);
	}

	// 晋升期间保持不小于客户端视距，防止预加载外圈区块被裁掉
	@WrapOperation(
		method = {"handleLogin", "handleSetChunkCacheRadius"},
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Options;setServerRenderDistance(I)V"
		)
	)
	private void nls$keepPromotedRenderDistance(
		final Options options, final int radius, final Operation<Void> original
	) {
		int effective = WorldPreload.isPromotingLevel(this.level) || WorldPreload.keepsPromotedRenderDistance()
			? Math.max(radius, options.renderDistance().get())
			: radius;
		original.call(options, effective);
	}

	// 清理旧世界引用前退役其未执行的光照队列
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

	// 占位阶段阻止向真实连接发送聊天消息
	@WrapMethod(method = "sendChat")
	private void nls$blockChatPacket(final String message, final Operation<Void> original) {
		if (!NoLoadingScreen.blockOutgoingMessage(false)) original.call(message);
	}

	// 拦截本地配置命令并在占位阶段阻止发送服务端命令
	@WrapMethod(method = "sendCommand")
	private void nls$blockCommandPacket(final String command, final Operation<Void> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return;
		original.call(command);
	}

	// 占位阶段阻止聊天点击触发的无人值守命令
	@WrapMethod(method = "sendUnattendedCommand")
	private void nls$blockClickedCommand(
		final String command, final Screen returnScreen, final Operation<Void> original
	) {
		if (!NoLoadingScreen.blockOutgoingMessage(true)) original.call(command, returnScreen);
	}

	// 非占位构造完成后通知配置阶段已结束
	@Inject(
		method = "<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/Connection;Lnet/minecraft/client/multiplayer/CommonListenerCookie;)V",
		at = @At("RETURN")
	)
	private void nls$configurationFinished(final CallbackInfo ci) {
		if (!PlaceholderWorld.isBuilding()) {
			NoLoadingScreen.onConfigurationFinished();
		}
	}

	// 进入重配置清场前通知状态机捕获当前场景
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

	// 重配置包处理完成后更新状态机
	@WrapMethod(method = "handleConfigurationStart")
	private void nls$configurationStarted(
		final ClientboundStartConfigurationPacket packet, final Operation<Void> original
	) {
		original.call(packet);
		NoLoadingScreen.onConfigurationStarted();
	}

	// 统计登录耗时、补种预加载区块并在 finally 收尾晋升态
	@WrapMethod(method = "handleLogin")
	private void nls$measureLogin(final ClientboundLoginPacket packet, final Operation<Void> original) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean onClientThread = minecraft != null && minecraft.isSameThread();
		long timing = onClientThread ? LoadingWork.startTiming() : 0L;
		try {
			original.call(packet);
			// 登录完成后在主线程同步晋升玩家态并注入预加载区块
			if (onClientThread && this.level != null) {
				WorldPreload.applyPromotedClientState(minecraft.player);
				WorldPreload.seedRealLevel(minecraft, (ClientPacketListener) (Object) this, this.level, this.serverChunkRadius);
			}
		} finally {
			// 无论成功或异常均结束登录计时与晋升状态
			LoadingWork.endTiming(LoadingWork.Stage.LOGIN, timing);
			if (onClientThread) {
				WorldPreload.finishPromotion();
			}
		}
	}

	// 主线程开始处理登录包时通知状态机
	@Inject(
		method = "handleLogin",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$loginStarting(final ClientboundLoginPacket packet, final CallbackInfo ci) {
		NoLoadingScreen.onLoginStart(packet);
	}

	// 主线程开始处理重生包时区分同维度或跨维度切换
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

	// 初始传送包处理期间保留预加载提前位移状态
	@WrapMethod(method = "handleMovePlayer")
	private void nls$preservePreloadAcrossTeleport(
		final ClientboundPlayerPositionPacket packet, final Operation<Void> original
	) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || !minecraft.isSameThread()) {
			original.call(packet);
			return;
		}
		var pos = packet.change().position();
		WorldPreload.preserveAcrossInitialTeleport(
			minecraft.player,
			pos.x,
			pos.y,
			pos.z,
			() -> original.call(packet)
		);
	}

	// 收到服务端位置同步后通知核心退出等待
	@Inject(method = "handleMovePlayer", at = @At("RETURN"))
	private void nls$followServerPosition(
		final ClientboundPlayerPositionPacket packet, final CallbackInfo ci
	) {
		NoLoadingScreen.onPlayerPositionReceived();
	}

	// 属性更新后恢复预加载期间的疾跑状态
	@Inject(method = "handleUpdateAttributes", at = @At("RETURN"))
	private void nls$preserveSprintAcrossAttributes(
		final ClientboundUpdateAttributesPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onUpdateAttributes(Minecraft.getInstance().player);
	}

	// 进入新世界等待前先应用晋升玩家客户端状态
	@Inject(method = "startWaitingForNewLevel", at = @At("HEAD"))
	private void nls$applyPromotedStateBeforeWaiting(
		final LocalPlayer player, final ClientLevel level, final LevelLoadingScreen.Reason reason, final CallbackInfo ci
	) {
		WorldPreload.applyPromotedClientState(player);
	}

	// 通知状态机已进入新世界等待阶段
	@Inject(method = "startWaitingForNewLevel", at = @At("RETURN"))
	private void nls$onWaitingForNewLevel(
		final LocalPlayer player, final ClientLevel level, final LevelLoadingScreen.Reason reason, final CallbackInfo ci
	) {
		NoLoadingScreen.onWaitingForNewLevel();
	}

	// 非预加载注入的区块包视为服务端权威区块
	@Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
	private void nls$markAuthoritativeChunk(
		final ClientboundLevelChunkWithLightPacket packet, final CallbackInfo ci
	) {
		if (!WorldPreload.isInjectingPacket()) {
			WorldPreload.onAuthoritativeChunk(packet.getX(), packet.getZ());
		}
	}

	// 服务端卸载区块时同步清除对应的预加载种子记录
	@Inject(method = "handleForgetLevelChunk", at = @At("RETURN"))
	private void nls$clearUnloadedSeed(
		final ClientboundForgetLevelChunkPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onAuthoritativeChunk(packet.pos().x(), packet.pos().z());
	}

	// 接收区块阶段忽略入服自带的标题时间重置，保护跨服保留标题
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
