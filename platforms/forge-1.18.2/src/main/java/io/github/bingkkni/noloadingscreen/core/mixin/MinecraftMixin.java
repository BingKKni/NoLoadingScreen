package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.bingkkni.noloadingscreen.core.JoinClassWarmup;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.LocalSkinPreloader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PacketTasks;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import io.github.bingkkni.noloadingscreen.core.platform.RegistryLoader;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 挂载 1.18.2 占位世界绑定、任务/数据包分帧预算与单人启动/保存循环。 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow public @Nullable ClientLevel level;
	@Shadow private @Nullable Overlay overlay;
	@Shadow private @Nullable Connection pendingConnection;
	@Shadow private void runTick(final boolean renderLevel) { throw new AssertionError(); }
	@Shadow private void updateLevelInEngines(final @Nullable ClientLevel level) { throw new AssertionError(); }

	@Unique private boolean nls$startupPreloaded;
	@Unique private boolean nls$drainingTasks;
	@Unique private @Nullable ClientLevel nls$savingTeardownLevel;
	@Unique private RegistryAccess.@Nullable Frozen nls$preparedStemRegistries;

	// 启动遮罩消失时触发首次预热（类、皮肤、占位注册表）
	@Inject(method = "setOverlay", at = @At("HEAD"))
	private void nls$preloadStartup(final @Nullable Overlay incoming, final CallbackInfo ci) {
		if (this.nls$startupPreloaded || this.overlay == null || incoming != null) return;
		this.nls$startupPreloaded = true;
		Minecraft minecraft = (Minecraft) (Object) this;
		JoinClassWarmup.prepare();
		LocalSkinPreloader.preload(
			minecraft.getUser().getGameProfile(),
			minecraft.getMinecraftSessionService(),
			minecraft.getSkinManager(),
			minecraft
		);
		PlaceholderRegistries.preload();
	}

	// 客户端 tick 头部释放占位绑定并驱动占位世界 tick
	@Inject(method = "tick", at = @At("HEAD"))
	private void nls$tick(final CallbackInfo ci) {
		PlaceholderWorld.releaseAll();
		NoLoadingScreen.tickPlaceholder();
	}

	// 加载与占位阶段暂停菜单背景音乐
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager;tick()V"))
	private void nls$pauseMenuMusicWhileLoading(final MusicManager musicManager, final Operation<Void> original) {
		if (!NoLoadingScreen.isLoading() && !PlaceholderWorld.active()) {
			original.call(musicManager);
		}
	}

	// 为主线程任务队列开启数据包与客户端任务分帧预算
	@WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runAllTasks()V"))
	private void nls$measureClientTasks(final Minecraft minecraft, final Operation<Void> original) {
		if (this.nls$drainingTasks) {
			original.call(minecraft);
			return;
		}
		this.nls$drainingTasks = true;
		LoadingWork.PACKETS.begin();
		LoadingWork.CLIENT_TASKS.begin();
		try {
			original.call(minecraft);
		} finally {
			// 退出队列清空态并收束本帧预算统计
			this.nls$drainingTasks = false;
			LoadingWork.CLIENT_TASKS.end();
			LoadingWork.PACKETS.end();
		}
	}

	// 预算耗尽时让出剩余任务，避免渲染线程卡顿
	@ModifyReturnValue(method = "shouldRun(Ljava/lang/Runnable;)Z", at = @At("RETURN"))
	private boolean nls$yieldLoadingTasks(final boolean original, final Runnable runnable) {
		if (!original || !this.nls$drainingTasks) return original;
		boolean exhausted = PacketTasks.isPacketTask(runnable)
			? LoadingWork.PACKETS.exhausted()
			: LoadingWork.CLIENT_TASKS.exhausted();
		return !exhausted;
	}

	// 统计单次客户端 tick 耗时
	@WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;tick()V"))
	private void nls$measureClientTick(final Minecraft minecraft, final Operation<Void> original) {
		long timing = LoadingWork.startTiming();
		try {
			original.call(minecraft);
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.CLIENT_TICK, timing);
		}
	}

	// 同步当前帧率上限以计算帧预算
	@ModifyReturnValue(method = "getFramerateLimit", at = @At("RETURN"))
	private int nls$recordFrameLimit(final int limit) {
		LoadingWork.frameLimit(limit);
		return limit;
	}

	// 加载期间按 Esc 打开占位暂停菜单
	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void nls$pauseLoading(final boolean suppressPauseMenu, final CallbackInfo ci) {
		if (NoLoadingScreen.openLoadingPauseScreen()) ci.cancel();
	}

	// 占位阶段仅派发安全快捷键，无玩家时跳过原版按键处理
	@WrapOperation(
		method = "tick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;handleKeybinds()V")
	)
	private void nls$handlePlaceholderKeybinds(final Minecraft minecraft, final Operation<Void> original) {
		if (PlaceholderWorld.active()) {
			PlaceholderWorld.handleSafeKeybinds();
			return;
		}
		if (minecraft.player == null) return;
		original.call(minecraft);
	}

	// 鼠标转向期间临时绑定占位世界以支持环顾
	@Redirect(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;turnPlayer()V")
	)
	private void nls$mouseLook(final MouseHandler mouseHandler) {
		if (PlaceholderWorld.bind()) {
			try {
				mouseHandler.turnPlayer();
			} finally {
				// 恢复绑定前的世界上下文
				PlaceholderWorld.unbind();
			}
			return;
		}
		mouseHandler.turnPlayer();
	}

	// 帧渲染期间绑定占位世界、兜底异常并统计帧耗时
	@WrapOperation(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render(FJZ)V")
	)
	private void nls$renderFrame(
		final GameRenderer renderer,
		final float partialTick,
		final long nanoTime,
		final boolean renderLevel,
		final Operation<Void> original
	) {
		long timing = LoadingWork.startTiming();
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(
				renderer,
				partialTick,
				nanoTime,
				renderLevel || bound
			);
		} catch (Throwable failure) {
			if (!bound) throw failure;
			Minecraft client = (Minecraft) (Object) this;
			try {
				client.renderBuffers().bufferSource().endBatch();
				client.renderBuffers().crumblingBufferSource().endBatch();
			} catch (Throwable ignored) {}
			PlaceholderWorld.onRenderFailed(failure);
		} finally {
			// 解绑占位世界并结束帧耗时统计
			if (bound) PlaceholderWorld.unbind();
			LoadingWork.endTiming(LoadingWork.Stage.RENDER_FRAME, timing);
		}
	}

	// 加速加载时跳过切屏附带的强制同步帧
	@WrapOperation(
		method = {"updateScreenAndTick", "forceSetScreen"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$skipForcedFrame(final Minecraft minecraft, final boolean renderLevel, final Operation<Void> original) {
		if (NoLoadingScreen.acceleratesLoading()) {
			Screen screen = ClientUi.screen(minecraft);
			if ((screen == null && (minecraft.level != null || PlaceholderWorld.active()))
				|| ScreenTransitions.isTerrainLoadingScreen(screen)
				|| screen instanceof ProgressScreen) {
				return;
			}
		}
		original.call(minecraft, renderLevel);
	}

	// 加速加载时跳过进图进度屏，仅清空 pendingConnection
	@WrapOperation(
		method = "setLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$skipJoiningProgressScreen(final Minecraft minecraft, final Screen progressScreen, final Operation<Void> original) {
		if (NoLoadingScreen.acceleratesLoading()) {
			this.pendingConnection = null;
			return;
		}
		original.call(minecraft, progressScreen);
	}

	@Unique
	private @Nullable WorldStem nls$preparedStem;

	// 读取旧存档入口，标记开始准备世界资源
	@Inject(method = "loadLevel", at = @At("HEAD"))
	private void nls$preparingResources(final CallbackInfo ci) {
		NoLoadingScreen.onPreparingResources(null, null);
	}

	// 新建世界入口，标记开始准备新建世界资源
	@Inject(method = "createLevel", at = @At("HEAD"))
	private void nls$preparingCreation(final CallbackInfo ci) {
		NoLoadingScreen.onPreparingResources(null, null, true);
	}

	// 1.18.2 构建 WorldStem 等待期间按帧驱动占位渲染
	@WrapOperation(
		method = "makeWorldStem(Lnet/minecraft/server/packs/repository/PackRepository;ZLnet/minecraft/server/WorldStem$DataPackConfigSupplier;Lnet/minecraft/server/WorldStem$WorldDataSupplier;)Lnet/minecraft/server/WorldStem;",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;managedBlock(Ljava/util/function/BooleanSupplier;)V"
		)
	)
	private void nls$interactiveResourceWait(
		final Minecraft minecraft, final BooleanSupplier done, final Operation<Void> original
	) {
		if (!NoLoadingScreen.preparingResources()) {
			original.call(minecraft, done);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			original.call(minecraft, (BooleanSupplier) () -> {
				if (done.getAsBoolean()) return true;
				if (!NoLoadingScreen.preparationCancelled()) {
					LoadingWaitLoop.frameIfDue(minecraft);
				}
				return done.getAsBoolean();
			});
		} finally {
			// 退出资源准备等待循环
			LoadingWaitLoop.end();
		}
	}

	// 缓存刚构建的 WorldStem 注册表供后续占位场景使用
	@ModifyReturnValue(
		method = "makeWorldStem(Lnet/minecraft/server/packs/repository/PackRepository;ZLnet/minecraft/server/WorldStem$DataPackConfigSupplier;Lnet/minecraft/server/WorldStem$WorldDataSupplier;)Lnet/minecraft/server/WorldStem;",
		at = @At("RETURN")
	)
	private WorldStem nls$capturePreparedWorldStem(final WorldStem stem) {
		this.nls$preparedStemRegistries = stem != null ? stem.registryAccess() : null;
		return stem;
	}

	// 准备阶段被取消时释放 WorldStem/PackRepository/存档锁，否则启动单人预载
	@Inject(
		method = "doLoadLevel",
		remap = false,
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/WorldStem;worldData()Lnet/minecraft/world/level/storage/WorldData;",
			remap = true
		),
		cancellable = true
	)
	private void nls$abortCancelledPreparation(
		final CallbackInfo ci,
		@Local final LevelStorageAccess access,
		@Local final PackRepository packs,
		@Local final WorldStem stem
	) {
		if (NoLoadingScreen.consumeCancelledPreparation()) {
			stem.close();
			packs.close();
			try {
				access.close();
			} catch (Exception ignored) {
			}
			ci.cancel();
			return;
		}
		this.nls$preparedStem = stem;
		NoLoadingScreen.beginSingleplayerPreload(access, null);
	}

	// 按加载器能力决定是否跳过集成服务端就绪阻塞
	@Redirect(
		method = "doLoadLevel",
		remap = false,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isReady()Z", remap = true)
	)
	private boolean nls$dontFreezeWhileServerBoots(final IntegratedServer server) {
		return (NoLoadingScreen.acceleratesSingleplayerWorld() && LoaderServices.allowsEarlyLocalConnection()) || server.isReady();
	}

	@Unique private boolean nls$bootWaitActive;

	// doLoadLevel 入口清理缓存并启动等待帧时钟
	@Inject(method = "doLoadLevel", at = @At("HEAD"), remap = false)
	private void nls$beginBootWaitClock(final CallbackInfo ci) {
		this.nls$preparedStemRegistries = null;
		this.nls$preparedStem = null;
		this.nls$bootWaitActive = NoLoadingScreen.acceleratesSingleplayerWorld();
		if (this.nls$bootWaitActive) {
			LoadingWaitLoop.begin();
		}
	}

	// doLoadLevel 返回时清理缓存并停止等待帧时钟
	@Inject(method = "doLoadLevel", at = @At("RETURN"), remap = false)
	private void nls$endBootWaitClock(final CallbackInfo ci) {
		this.nls$preparedStemRegistries = null;
		this.nls$preparedStem = null;
		if (this.nls$bootWaitActive) {
			this.nls$bootWaitActive = false;
			LoadingWaitLoop.end();
		}
	}

	// 服务端启动等待期间改为驱动占位交互帧
	@Redirect(
		method = "doLoadLevel",
		remap = false,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V", remap = true)
	)
	private void nls$bootWaitFrame(final Minecraft minecraft, final boolean renderLevel) {
		if (LoadingWaitLoop.active() && PlaceholderWorld.active()) LoadingWaitLoop.frame(minecraft);
		else this.runTick(renderLevel);
	}

	// 准备阶段无真实世界时跳过 clearLevel 以保留占位场景
	@WrapOperation(
		method = "doLoadLevel",
		remap = false,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;clearLevel()V", remap = true)
	)
	private void nls$keepPreparedScene(final Minecraft minecraft, final Operation<Void> original) {
		if (!(NoLoadingScreen.preparingWorld()
			&& minecraft.level == null
			&& minecraft.player == null
			&& minecraft.getSingleplayerServer() == null
			&& this.pendingConnection == null)) {
			original.call(minecraft);
		} else if (minecraft.getMusicManager() != null) {
			minecraft.getMusicManager().stopPlaying();
		}
	}

	// 集成服务端线程启动前进入新建世界预览流程
	@Inject(
		method = "doLoadLevel", remap = false,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;spin(Ljava/util/function/Function;)Lnet/minecraft/server/MinecraftServer;", remap = true)
	)
	private void nls$beginCreationPreview(final CallbackInfo ci) {
		NoLoadingScreen.beginNewWorldPreview(this.nls$preparedStem);
	}

	// 拦截 LevelLoadingScreen 切换以启动单人占位加载
	@WrapOperation(
		method = "doLoadLevel",
		remap = false,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V", remap = true)
	)
	private void nls$singleplayerLoadStarted(
		final Minecraft minecraft,
		final Screen screen,
		final Operation<Void> original
	) {
		if (screen instanceof LevelLoadingScreen loadingScreen) {
			if (this.nls$preparedStem != null) {
				NoLoadingScreen.onSingleplayerLoadStartWithStem(this.nls$preparedStem, loadingScreen);
			} else {
				RegistryAccess.Frozen registries = this.nls$preparedStemRegistries != null
					? this.nls$preparedStemRegistries
					: RegistryLoader.load();
				NoLoadingScreen.onSingleplayerLoadStart(registries, loadingScreen);
			}
		}
		original.call(minecraft, screen);
	}

	// 退出世界时通知断线、捕获保存期画面并在结束后清理
	@WrapMethod(method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V")
	private void nls$clearLevel(final Screen screen, final Operation<Void> original) {
		NoLoadingScreen.onDisconnected();
		SavingWorldView.capture();
		this.nls$savingTeardownLevel = null;
		try {
			original.call(screen);
		} finally {
			// 确保退出保存视图与临时拆除引用
			this.nls$savingTeardownLevel = null;
			SavingWorldView.finish();
		}
	}

	// 卸载世界前挂载保存期保留场景，避免保存时闪现泥土屏
	@WrapOperation(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$installSavingWorld(final Minecraft minecraft, final Screen screen, final Operation<Void> original) {
		if (SavingWorldView.pending() && this.level != null) {
			ClientLevel outgoingLevel = this.level;
			this.nls$savingTeardownLevel = outgoingLevel;
			this.level = null;
			this.pendingConnection = null;
			SavingWorldView.install();
			if (SavingWorldView.retainingScene()) {
				ClientUi.setScreen(minecraft, screen);
				LoadingWaitLoop.frame(minecraft);
				return;
			}
			this.level = outgoingLevel;
			this.nls$savingTeardownLevel = null;
		}
		original.call(minecraft, screen);
	}

	// 保存期间伪造非空 level 让原版保存等待循环继续执行
	@ModifyExpressionValue(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;",
			opcode = Opcodes.GETFIELD
		)
	)
	private ClientLevel nls$preserveSaveLoopCondition(final ClientLevel current) {
		return current != null ? current : this.nls$savingTeardownLevel;
	}

	// 保存期间改由等待循环按帧刷新保留场景
	@Redirect(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$interactiveSaveFrame(final Minecraft minecraft, final boolean renderLevel) {
		if (SavingWorldView.retainingScene()) LoadingWaitLoop.frame(minecraft);
		else this.runTick(renderLevel);
	}

	// 断开 GUI 前结束保存期保留场景
	@Inject(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;onDisconnected()V")
	)
	private void nls$finishSavingWorldBeforeTeardown(final Screen screen, final CallbackInfo ci) {
		this.nls$savingTeardownLevel = null;
		SavingWorldView.finish();
	}

	// 待接管世界时跳过渲染引擎清空，仅停止音效
	@Redirect(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;)V")
	)
	private void nls$keepEnginesForAdoption(final Minecraft minecraft, final ClientLevel targetLevel) {
		if (NoLoadingScreen.shouldKeepEnginesForAdoption()) {
			minecraft.getSoundManager().stop();
			return;
		}
		this.updateLevelInEngines(targetLevel);
	}

	// 切入新 ClientLevel 前记录拆除与时间线起点
	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$setLevelStart(final ClientLevel incoming, final CallbackInfo ci) {
		NoLoadingScreen.onLevelTornDown();
		NoLoadingScreen.markTimeline("Client world assembly started");
	}

	// 切入新 ClientLevel 后记录时间线终点
	@Inject(method = "setLevel", at = @At("RETURN"))
	private void nls$setLevelEnd(final ClientLevel incoming, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world assembly completed");
	}
}
