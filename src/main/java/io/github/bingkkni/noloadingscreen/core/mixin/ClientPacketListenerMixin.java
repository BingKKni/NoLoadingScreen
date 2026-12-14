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
import io.github.bingkkni.noloadingscreen.core.platform.SceneFactory;
import java.util.BitSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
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
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import java.util.Iterator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 协调游戏协议切换、预加载世界晋升、跨服 HUD 保留与发包拦截。 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin implements PreloadLevelTarget, PreloadChunkTarget {
	@Shadow private ClientLevel level;
	@Shadow private int serverChunkRadius;
	@Shadow public abstract boolean hasClientLoaded();

	@Override
	public void nls$bindLevel(final ClientLevel level) {
		this.level = level;
	}

	@Shadow protected abstract void applyLightData(int x, int z, ClientboundLightUpdatePacketData data, boolean dirty);
	@Shadow protected abstract void enableChunkLight(LevelChunk chunk, int x, int z);

	// 离线占位场景直接安装预解码区块并排入光照任务
	@Override
	public void nls$installPreloadChunk(final ClientboundLevelChunkWithLightPacket packet) {
		int x = SceneFactory.chunkX(packet);
		int z = SceneFactory.chunkZ(packet);
		var light = SceneFactory.installChunkData(this.level, packet);
		this.level.queueLightUpdate(() -> {
			this.applyLightData(x, z, light, false);
			LevelChunk chunk = this.level.getChunkSource().getChunk(x, z, false);
			if (chunk == null) return;
			this.enableChunkLight(chunk, x, z);
		});
	}

	// 跨服保留 HUD 时跳过聊天历史恢复以防覆盖实时记录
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

	// 登录建图时优先复用待晋升的预加载 ClientLevel
	@WrapOperation(
		method = "handleLogin",
		at = @At(
			value = "NEW",
			target = "(Lnet/minecraft/client/multiplayer/ClientPacketListener;Lnet/minecraft/client/multiplayer/ClientLevel$ClientLevelData;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/core/Holder;IILnet/minecraft/client/renderer/extract/LevelExtractor;ZJI)Lnet/minecraft/client/multiplayer/ClientLevel;"
		)
	)
	private ClientLevel nls$reusePromotedLevel(
		final ClientPacketListener listener,
		final ClientLevel.ClientLevelData levelData,
		final ResourceKey<Level> dimension,
		final Holder<DimensionType> dimensionType,
		final int chunkRadius,
		final int simulationDistance,
		final LevelExtractor levelExtractor,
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
			levelExtractor, isDebug, biomeZoomSeed, seaLevel
		);
	}

	// 绑定新世界前同步服务端视距，晋升时保留本地视距下限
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

	// 晋升会话中维持不低于本地视距的服务端区块半径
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

	// 释放旧世界前退役其光照更新队列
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

	// 加载期拦截普通聊天发包
	@WrapMethod(method = "sendChat")
	private void nls$blockChatPacket(final String message, final Operation<Void> original) {
		if (!NoLoadingScreen.blockOutgoingMessage(false)) original.call(message);
	}

	// 优先执行本地 /nls 命令，并在加载期拦截命令发包
	@WrapMethod(method = "sendCommand")
	private void nls$blockCommandPacket(final String command, final Operation<Void> original) {
		if (SettingsCommand.execute("/" + command) || NoLoadingScreen.blockOutgoingMessage(true)) return;
		original.call(command);
	}

	// 加载期拦截聊天点击触发的无确认命令
	@WrapMethod(method = "sendUnattendedCommand")
	private void nls$blockClickedCommand(
		final String command, final Screen returnScreen, final Operation<Void> original
	) {
		if (!NoLoadingScreen.blockOutgoingMessage(true)) original.call(command, returnScreen);
	}

	// 真实游戏监听器构造完毕时标记配置阶段结束
	@Inject(
		method = "<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/Connection;Lnet/minecraft/client/multiplayer/CommonListenerCookie;)V",
		at = @At("RETURN")
	)
	private void nls$configurationFinished(final CallbackInfo ci) {
		if (!PlaceholderWorld.isBuilding()) {
			NoLoadingScreen.onConfigurationFinished();
		}
	}

	// 进入重配置清空世界前捕获保留场景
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

	// 在原方法与其他 RETURN 注入完成后通知配置阶段已启动
	@WrapMethod(method = "handleConfigurationStart")
	private void nls$configurationStarted(
		final ClientboundStartConfigurationPacket packet, final Operation<Void> original
	) {
		original.call(packet);
		NoLoadingScreen.onConfigurationStarted();
	}

	// 计时登录处理、回填晋升状态并向真实世界播种预加载区块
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

	// 切换主线程后立即触发登录开始与晋升准备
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

	// 维度切换或重生包到达时记录加载场景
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

	// 在首次服务端传送期间保留预加载位置与朝向平滑交接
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

	// 收到服务端坐标后更新玩家位置保持锚点
	@Inject(method = "handleMovePlayer", at = @At("RETURN"))
	private void nls$followServerPosition(
		final ClientboundPlayerPositionPacket packet, final CallbackInfo ci
	) {
		NoLoadingScreen.onPlayerPositionReceived();
	}

	// 属性同步后恢复晋升玩家的疾跑速度修饰符
	@Inject(method = "handleUpdateAttributes", at = @At("RETURN"))
	private void nls$preserveSprintAcrossAttributes(
		final ClientboundUpdateAttributesPacket packet, final CallbackInfo ci
	) {
		WorldPreload.onUpdateAttributes(Minecraft.getInstance().player);
	}

	// 进入等待新世界前先行回填晋升玩家视角与姿态
	@Inject(method = "startWaitingForNewLevel", at = @At("HEAD"))
	private void nls$applyPromotedStateBeforeWaiting(
		final LocalPlayer player, final ClientLevel level, final LevelLoadingScreen.Reason reason, final CallbackInfo ci
	) {
		WorldPreload.applyPromotedClientState(player);
	}

	// 标记进入等待区块阶段
	@Inject(method = "startWaitingForNewLevel", at = @At("RETURN"))
	private void nls$onWaitingForNewLevel(
		final LocalPlayer player, final ClientLevel level, final LevelLoadingScreen.Reason reason, final CallbackInfo ci
	) {
		NoLoadingScreen.onWaitingForNewLevel();
	}

	// 真实服务端区块包到达后解除对应预加载种子标记
	@Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
	private void nls$markAuthoritativeChunk(
		final ClientboundLevelChunkWithLightPacket packet, final CallbackInfo ci
	) {
		if (!WorldPreload.isInjectingPacket()) {
			WorldPreload.onAuthoritativeChunk(SceneFactory.chunkX(packet), SceneFactory.chunkZ(packet));
		}
	}

	// 记录晋升世界更新的光照区段以便后续标脏重绘
	@Inject(method = "readSectionList", at = @At("RETURN"))
	private void nls$recordAppliedLight(final int x, final int z, final LevelLightEngine engine,
		final LightLayer layer, final BitSet data, final BitSet empty, final Iterator<byte[]> updates,
		final boolean dirty, final CallbackInfo ci
	) {
		if (!WorldPreload.touchesRetainedLight(this.level, x, z)) return;
		WorldPreload.recordPromotionLight(x, z, engine.getMinLightSection(), data, empty);
	}

	// 区块卸载时同步清理种子标记与待标脏光照记录
	@Inject(method = "handleForgetLevelChunk", at = @At("RETURN"))
	private void nls$clearUnloadedSeed(
		final ClientboundForgetLevelChunkPacket packet, final CallbackInfo ci
	) {
		var pos = packet.pos();
		WorldPreload.onAuthoritativeChunk(pos.x(), pos.z());
		WorldPreload.forgetPromotionLight(this.level, pos.x(), pos.z());
	}

	// 跨服保留标题动画时吞掉进服自带的标题重置包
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
