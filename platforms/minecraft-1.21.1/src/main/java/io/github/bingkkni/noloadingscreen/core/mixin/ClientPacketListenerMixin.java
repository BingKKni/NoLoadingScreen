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
import io.github.bingkkni.noloadingscreen.core.platform.ClientReadiness;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.Holder;
import net.minecraft.network.Connection;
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

/** 1.21.1 协调 Play 协议切换、跨服 HUD 连续性与预加载世界晋升。 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin implements PreloadLevelTarget, PreloadChunkTarget {
	@Shadow private ClientLevel level;
	@Shadow private int serverChunkRadius;

	@Override
	public void nls$bindLevel(final ClientLevel level) {
		this.level = level;
	}

	@Shadow protected abstract void updateLevelChunk(int x, int z, ClientboundLevelChunkPacketData data);
	@Shadow protected abstract void applyLightData(int x, int z, ClientboundLightUpdatePacketData data);
	@Shadow protected abstract void enableChunkLight(LevelChunk chunk, int x, int z);

	// 直接向占位或目标 ClientLevel 挂载预加载区块与光照数据
	@Override
	public void nls$installPreloadChunk(final ClientboundLevelChunkWithLightPacket packet) {
		int x = packet.getX();
		int z = packet.getZ();
		this.updateLevelChunk(x, z, packet.getChunkData());
		var light = packet.getLightData();
		this.level.queueLightUpdate(() -> {
			this.applyLightData(x, z, light);
			LevelChunk chunk = this.level.getChunkSource().getChunk(x, z, false);
			if (chunk == null) return;
			this.enableChunkLight(chunk, x, z);
		});
	}

	// 跨服保留 HUD 时跳过聊天记录状态覆盖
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

	// 登录建图时优先复用已预加载并待晋升的 ClientLevel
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
			return WorldPreload.consumePromotedLevel(listener, levelData, this.serverChunkRadius, simulationDistance);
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

	// 晋升期间保留不低于本地渲染距离的视距，防止预载区块被提前裁剪
	@WrapOperation(
		method = {"handleLogin", "handleSetChunkCacheRadius"},
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Options;setServerRenderDistance(I)V"
		)
	)
	private void nls$preservePromotedViewDistance(
		final Options options, final int distance, final Operation<Void> original
	) {
		if (WorldPreload.isPromotingLevel(this.level) || WorldPreload.keepsPromotedRenderDistance() || WorldPreload.hasPendingPromotion()) {
			original.call(options, Math.max(distance, WorldPreloadPlatform.renderDistance(Minecraft.getInstance())));
		} else {
			original.call(options, distance);
		}
	}

	// 挂载真实世界前同步服务端视距，并在存在保留场景时执行平滑交接
	@WrapOperation(
		method = "handleLogin",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/gui/screens/ReceivingLevelScreen$Reason;)V"
		)
	)
	private void nls$applyIncomingViewDistance(
		final Minecraft minecraft,
		final ClientLevel incoming,
		final ReceivingLevelScreen.Reason reason,
		final Operation<Void> original
	) {
		if (WorldPreload.isPromotingLevel(incoming)) {
			minecraft.options.setServerRenderDistance(Math.max(this.serverChunkRadius, WorldPreloadPlatform.renderDistance(minecraft)));
		} else if (NoLoadingScreen.acceleratesLoading()) {
			// 按目标服务端视距分配初始渲染器视图范围
			minecraft.options.setServerRenderDistance(this.serverChunkRadius);
		}
		if (NoLoadingScreen.hasRetainedTransferScene(minecraft)) {
			PlaceholderWorld.handoff(minecraft, () -> original.call(minecraft, incoming, reason));
		} else {
			original.call(minecraft, incoming, reason);
		}
	}

	// 清理旧世界前退役其光照更新队列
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

	// 占位阶段拦截外发聊天包
	@WrapMethod(method = "sendChat")
	private void nls$blockChatPacket(final String message, final Operation<Void> original) {
		if (!NoLoadingScreen.blockOutgoingMessage(false)) original.call(message);
	}

	// 优先处理本地设置命令，并在占位阶段拦截外发指令包
	@WrapMethod(method = "sendCommand")
	private void nls$blockCommandPacket(final String command, final Operation<Void> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return;
		original.call(command);
	}

	// 优先处理本地设置命令，并在占位阶段拦截无签名指令包
	@WrapMethod(method = "sendUnsignedCommand")
	private boolean nls$blockClickedCommand(final String command, final Operation<Boolean> original) {
		if (SettingsCommand.execute("/" + command)) return true;
		if (NoLoadingScreen.blockOutgoingMessage(true)) return false;
		return original.call(command);
	}

	// 真实监听器构造完成时标记配置阶段结束
	@Inject(
		method = "<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/Connection;Lnet/minecraft/client/multiplayer/CommonListenerCookie;)V",
		at = @At("RETURN")
	)
	private void nls$configurationFinished(
		final Minecraft minecraft,
		final Connection connection,
		final CommonListenerCookie cookie,
		final CallbackInfo ci
	) {
		if (!PlaceholderWorld.isBuilding()) {
			NoLoadingScreen.onConfigurationFinished();
		}
	}

	// 进入重配置前通知清理旧场景状态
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

	// 重配置启动后补全占位过渡状态
	@WrapMethod(method = "handleConfigurationStart")
	private void nls$configurationStarted(
		final ClientboundStartConfigurationPacket packet, final Operation<Void> original
	) {
		original.call(packet);
		NoLoadingScreen.onConfigurationStarted();
	}

	// 计时登录处理、同步晋升状态并向真实世界播种预载区块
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
		} catch (RuntimeException | Error failure) {
			if (onClientThread && NoLoadingScreen.hasRetainedTransferScene(minecraft)) PlaceholderWorld.uninstall();
			throw failure;
		} finally {
			// 登录结束结算耗时并释放晋升会话状态
			LoadingWork.endTiming(LoadingWork.Stage.LOGIN, timing);
			if (onClientThread) {
				WorldPreload.finishPromotion();
			}
		}
	}

	// 主线程开始处理登录包时推进加入阶段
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

	// 重生或切维包到达主线程时判断维度变化并触发过渡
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
			|| packet.commonPlayerSpawnInfo().dimension() != currentPlayer.level().dimension();
		NoLoadingScreen.onRespawnStarting(dimensionChanged);
	}

	// 初始位置同步包前后保留预载提前移动姿态并推进状态机
	@WrapMethod(method = "handleMovePlayer")
	private void nls$followServerPosition(
		final ClientboundPlayerPositionPacket packet, final Operation<Void> original
	) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || !minecraft.isSameThread()) {
			original.call(packet);
			return;
		}
		WorldPreload.preserveAcrossInitialTeleport(
			minecraft.player,
			packet.getX(),
			packet.getY(),
			packet.getZ(),
			() -> original.call(packet)
		);
		NoLoadingScreen.onPlayerPositionReceived();
	}

	// 属性同步包后维持预载阶段的疾跑状态
	@Inject(method = "handleUpdateAttributes", at = @At("RETURN"))
	private void nls$preserveSprintAcrossAttributes(
		final ClientboundUpdateAttributesPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onUpdateAttributes(Minecraft.getInstance().player);
	}

	// 服务端权威区块到达后解除对应预载区块标记
	@Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
	private void nls$markAuthoritativeChunkLoaded(
		final ClientboundLevelChunkWithLightPacket packet, final CallbackInfo ci
	) {
		if (!WorldPreload.isInjectingPacket()) {
			WorldPreload.onAuthoritativeChunk(packet.getX(), packet.getZ());
		}
	}

	// 服务端卸载区块时同步清理对应预载种子标记
	@Inject(method = "handleForgetLevelChunk", at = @At("RETURN"))
	private void nls$markAuthoritativeChunkUnloaded(
		final ClientboundForgetLevelChunkPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onAuthoritativeChunk(packet.pos().x, packet.pos().z);
	}

	// 进入新世界等待前补齐晋升后的客户端状态
	@Inject(method = "startWaitingForNewLevel", at = @At("HEAD"))
	private void nls$applyPromotedStateBeforeWaiting(
		final LocalPlayer player,
		final ClientLevel level,
		final ReceivingLevelScreen.Reason reason,
		final CallbackInfo ci
	) {
		WorldPreload.applyPromotedClientState(player);
	}

	// 标记已进入等待新世界区块阶段
	@Inject(method = "startWaitingForNewLevel", at = @At("RETURN"))
	private void nls$onWaitingForNewLevel(
		final LocalPlayer player,
		final ClientLevel level,
		final ReceivingLevelScreen.Reason reason,
		final CallbackInfo ci
	) {
		NoLoadingScreen.onWaitingForNewLevel();
	}

	// 跨服保留标题期间忽略初始清空标题时间包
	@Inject(
		method = "handleTitlesClear",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
			shift = At.Shift.AFTER
		),
		cancellable = true
	)
	private void nls$ignoreJoinTitleReset(
		final ClientboundClearTitlesPacket packet, final CallbackInfo ci
	) {
		Minecraft client = Minecraft.getInstance();
		if (packet.shouldResetTimes()
			&& !ClientReadiness.loaded(client.player)
			&& NoLoadingScreen.phase() == JoinPhase.RECEIVING_CHUNKS
			&& TransferHud.consumeJoinTitleReset(client)) {
			ci.cancel();
		}
	}
}
