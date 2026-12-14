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
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.FrameSurface;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.Connection;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 26.2+ 客户端主循环、占位绑定、任务帧预算与单人进退图生命周期钩子。 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow @Final private CompletableFuture<?> profileFuture;
	@Shadow private @Nullable Connection pendingConnection;
	@Unique private boolean nls$drainingTasks;

	// 游戏加载完成后后台预热进服类、本地皮肤与离线注册表
	@Inject(method = "onGameLoadFinished", at = @At("HEAD"))
	private void nls$preloadStartup(final CallbackInfo ci) {
		Minecraft minecraft = (Minecraft) (Object) this;
		JoinClassWarmup.prepare();
		LocalSkinPreloader.preload(minecraft.getUser().getProfileId(), this.profileFuture, minecraft.getSkinManager(), minecraft);
		PlaceholderRegistries.preload();
	}

	@Shadow
	private void updateLevelInEngines(final ClientLevel level) {
		throw new AssertionError();
	}

	// 准备领养当前世界时跳过引擎解绑，仅停止音效
	@Redirect(
		method = "clearClientLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;)V")
	)
	private void nls$keepEnginesForAdoption(final Minecraft minecraft, final ClientLevel level) {
		if (NoLoadingScreen.shouldKeepEnginesForAdoption()) {
			minecraft.getSoundManager().stop();
			return;
		}
		this.updateLevelInEngines(level);
	}

	// 每刻回收延迟清理任务并驱动占位场景更新
	@Inject(method = "tick", at = @At("HEAD"))
	private void nls$tick(final CallbackInfo ci) {
		PlaceholderWorld.releaseAll();
		NoLoadingScreen.tickPlaceholder();
	}

	// 加载与占位期间暂停菜单背景音乐步进
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager;tick()V"))
	private void nls$pauseMenuMusicWhileLoading(final MusicManager musicManager, final Operation<Void> original) {
		if (!NoLoadingScreen.isLoading() && !PlaceholderWorld.active()) {
			original.call(musicManager);
		}
	}

	// 加载期为主线程任务队列排空施加帧时间预算
	@WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runAllTasks()V"))
	private void nls$measureClientTasks(final Minecraft minecraft, final Operation<Void> original) {
		if (this.nls$drainingTasks) {
			original.call(minecraft);
			return;
		}
		this.nls$drainingTasks = true;
		LoadingWork.CLIENT_TASKS.begin();
		try {
			original.call(minecraft);
		} finally {
			this.nls$drainingTasks = false;
			LoadingWork.CLIENT_TASKS.end();
		}
	}

	// 任务帧预算耗尽时暂停继续出队，留出时间渲染
	@ModifyReturnValue(method = "shouldRun", at = @At("RETURN"))
	private boolean nls$yieldLoadingTasks(final boolean original) {
		return original && !(this.nls$drainingTasks && LoadingWork.CLIENT_TASKS.exhausted());
	}

	// 统计客户端 tick 阶段耗时
	@WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;tick()V"))
	private void nls$measureClientTick(final Minecraft minecraft, final Operation<Void> original) {
		long timing = LoadingWork.startTiming();
		try {
			original.call(minecraft);
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.CLIENT_TICK, timing);
		}
	}

	// 记录当前帧率上限供帧预算动态校准
	@ModifyExpressionValue(
		method = "renderFrame",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/renderer/state/GameRenderState;framerateLimit:I",
			opcode = Opcodes.GETFIELD
		)
	)
	private int nls$recordFrameLimit(final int limit) {
		LoadingWork.frameLimit(limit);
		return limit;
	}

	// 占位期按 Esc 时改开轻量暂停界面
	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void nls$pauseLoading(final boolean suppressPauseMenu, final CallbackInfo ci) {
		if (NoLoadingScreen.openLoadingPauseScreen()) ci.cancel();
	}

	// 占位期禁止打开好友/社交嵌套联机界面
	@Inject(method = "toggleFriendsScreen", at = @At("HEAD"), cancellable = true)
	private void nls$blockNestedJoinUi(final CallbackInfoReturnable<Boolean> cir) {
		if (PlaceholderWorld.active()) cir.setReturnValue(true);
	}

	// 占位期改走白名单安全按键处理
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

	// 视角转动前临时绑定占位玩家并在 finally 恢复
	@Redirect(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V")
	)
	private void nls$mouseLook(final MouseHandler mouseHandler) {
		if (PlaceholderWorld.bind()) {
			try {
				mouseHandler.handleAccumulatedMovement();
			} finally {
				PlaceholderWorld.unbind();
			}
			return;
		}
		mouseHandler.handleAccumulatedMovement();
	}

	// 渲染帧期间绑定占位世界，异常时退回并归还交换链表面
	@WrapMethod(method = "renderFrame")
	private void nls$renderFrame(final boolean advanceGameTime, final Operation<Void> original) {
		long timing = LoadingWork.startTiming();
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(advanceGameTime || bound && SavingWorldView.retainingScene());
		} catch (Throwable t) {
			if (!bound) throw t;
			PlaceholderWorld.onRenderFailed(t);
			if (!FrameSurface.handBack(Minecraft.getInstance())) throw t;
		} finally {
			if (bound) PlaceholderWorld.unbind();
			LoadingWork.endTiming(LoadingWork.Stage.RENDER_FRAME, timing);
		}
	}

	// 跳过加载或重配置切屏附带的同步强制渲染帧
	@Redirect(
		method = "setScreenAndShow",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"),
		require = 0
	)
	private void nls$skipForcedFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		if (NoLoadingScreen.acceleratesLoading()) {
			Screen screen = ClientUi.screen(minecraft);
			if ((screen == null && (minecraft.level != null || PlaceholderWorld.active()))
				|| screen instanceof LevelLoadingScreen
				|| screen instanceof ServerReconfigScreen) {
				return;
			}
		}
		minecraft.renderFrame(advanceGameTime);
	}

	// 集成服务端启动期间免阻塞等待，提前建立本地内存连接
	@Redirect(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isReady()Z")
	)
	private boolean nls$dontFreezeWhileServerBoots(final IntegratedServer server) {
		return (NoLoadingScreen.acceleratesSingleplayerWorld() && LoaderServices.allowsEarlyLocalConnection()) || server.isReady();
	}

	// 包裹单人世界启动等待循环时钟并在 finally 收尾
	@WrapMethod(method = "doWorldLoad")
	private void nls$bootWaitClock(
		final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final Optional<GameRules> rules, final boolean newWorld, final Operation<Void> original
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		if (!NoLoadingScreen.acceleratesSingleplayerWorld()) {
			original.call(access, packs, stem, rules, newWorld);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			original.call(access, packs, stem, rules, newWorld);
		} finally {
			LoadingWaitLoop.endScreenTick((Minecraft) (Object) this);
			LoadingWaitLoop.end();
		}
	}

	// 屏幕刻回调前临时暴露加载屏，确保进度追踪正常推进
	@Inject(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/LevelLoadingScreen;tick()V", shift = At.Shift.BEFORE)
	)
	private void nls$bootScreenTick(final CallbackInfo ci, @Local final LevelLoadingScreen screen) {
		if (NoLoadingScreen.acceleratesSingleplayerWorld()) LoadingWaitLoop.beginScreenTick((Minecraft) (Object) this, screen);
	}

	// 单人启动等待循环中用交互式等待帧替换阻塞渲染
	@Redirect(method = "doWorldLoad", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"))
	private void nls$bootWaitFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		LoadingWaitLoop.endScreenTick(minecraft);
		if (LoadingWaitLoop.active() && PlaceholderWorld.active()) LoadingWaitLoop.frame(minecraft);
		else minecraft.renderFrame(advanceGameTime);
	}

	// 已在准备阶段展示预加载场景时跳过冗余断线清屏
	@WrapOperation(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;disconnectWithProgressScreen()V")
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

	// 集成服务端拉起前初始化新建世界预览会话
	@Inject(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;spin(Ljava/util/function/Function;)Lnet/minecraft/server/MinecraftServer;")
	)
	private void nls$beginCreationPreview(
		final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final Optional<GameRules> rules, final boolean newWorld, final CallbackInfo ci
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		NoLoadingScreen.beginNewWorldPreview(stem);
	}

	// 捕获单人世界 WorldStem 与加载屏并启动预加载
	@WrapOperation(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$singleplayerLoadStarted(
		final Gui gui, final Screen screen, final Operation<Void> original,
		final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final Optional<GameRules> rules, final boolean newWorld
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		NoLoadingScreen.onSingleplayerLoadStartWithStem(stem, (LevelLoadingScreen) screen);
		original.call(gui, screen);
	}

	// 清空客户端世界前通知状态机并打点时间线
	@Inject(method = "clearClientLevel", at = @At("HEAD"))
	private void nls$clearLevelStart(final Screen screen, final CallbackInfo ci) {
		NoLoadingScreen.onClientLevelClearing(screen);
		NoLoadingScreen.markTimeline("Client world teardown started");
	}

	// 清空客户端世界后打点时间线
	@Inject(method = "clearClientLevel", at = @At("RETURN"))
	private void nls$clearLevelEnd(final Screen screen, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world teardown completed");
	}

	// 断开或保存退出时重置加载态、捕获保存保留画面并在 finally 收尾
	@WrapMethod(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V")
	private void nls$disconnect(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final Operation<Void> original
	) {
		NoLoadingScreen.onDisconnected();
		SavingWorldView.capture();
		try {
			original.call(screen, keepResourcePacks, stopSound);
		} finally {
			SavingWorldView.finish();
		}
	}

	// 切到保存进度屏前安装可交互保存占位画面
	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$showSavingWorld(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		SavingWorldView.install();
	}

	// 保存场景待接管时提前解绑 client.level，避免原版重复卸载
	@WrapOperation(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;onDisconnected()V")
	)
	private void nls$detachRetainedScene(final Hud hud, final Operation<Void> original) {
		original.call(hud);
		if (SavingWorldView.pending()) ((Minecraft) (Object) this).level = null;
	}

	// 保存等待期间保留交互式帧循环
	@Redirect(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V")
	)
	private void nls$interactiveSaveFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		if (SavingWorldView.retainingScene()) LoadingWaitLoop.frame(minecraft);
		else minecraft.renderFrame(advanceGameTime);
	}

	// 保存完成切回菜单前立即结束保存占位画面
	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreenAndShow(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$savingFinished(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		SavingWorldView.finish();
	}

	// 绑定新客户端世界前通知旧世界销毁并打点时间线
	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$setLevelStart(final ClientLevel level, final CallbackInfo ci) {
		NoLoadingScreen.onLevelTornDown(level);
		NoLoadingScreen.markTimeline("Client world assembly started");
	}

	// 绑定新客户端世界后打点时间线
	@Inject(method = "setLevel", at = @At("RETURN"))
	private void nls$setLevelEnd(final ClientLevel level, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world assembly completed");
	}
}
