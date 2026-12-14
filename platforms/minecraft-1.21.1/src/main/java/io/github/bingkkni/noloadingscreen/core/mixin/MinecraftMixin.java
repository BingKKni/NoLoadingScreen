package io.github.bingkkni.noloadingscreen.core.mixin;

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
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.Connection;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.1 客户端生命周期、任务预算与单人开服等待循环挂钩。 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow @Final private CompletableFuture<?> profileFuture;
	@Shadow private @Nullable Connection pendingConnection;
	@Unique private boolean nls$drainingTasks;

	// 跳过保存态、加载界面或占位阶段触发的强制同步渲染帧
	@Redirect(
		method = {"updateScreenAndTick", "forceSetScreen"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$skipForcedFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		Screen screen = ClientUi.screen(minecraft);
		if (SavingWorldView.pending() && SavingWorldView.isSavingScreen(screen)) {
			return;
		}
		if (NoLoadingScreen.acceleratesLoading()
			&& ((screen == null && (minecraft.level != null || PlaceholderWorld.active()))
				|| ScreenTransitions.isTerrainLoadingScreen(screen)
				|| screen instanceof ServerReconfigScreen)) {
			return;
		}
		WaitFrame.draw(minecraft, advanceGameTime);
	}

	// 启动完成后预热类、本地皮肤与占位注册表
	@Inject(method = "onGameLoadFinished", at = @At("HEAD"))
	private void nls$preloadStartup(final CallbackInfo ci) {
		Minecraft minecraft = (Minecraft) (Object) this;
		JoinClassWarmup.prepare();
		LocalSkinPreloader.preload(
			minecraft.getUser().getProfileId(),
			this.profileFuture,
			minecraft.getSkinManager(),
			minecraft
		);
		PlaceholderRegistries.preload();
	}

	@Shadow
	private void updateLevelInEngines(final ClientLevel level) {
		throw new AssertionError();
	}

	// 交接复用引擎期间仅停音频，不清空渲染与粒子引擎
	@Redirect(
		method = "clearClientLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;)V"
		)
	)
	private void nls$keepEnginesForAdoption(final Minecraft minecraft, final ClientLevel level) {
		if (NoLoadingScreen.shouldKeepEnginesForAdoption()) {
			minecraft.getSoundManager().stop();
			return;
		}
		this.updateLevelInEngines(level);
	}

	// 每 tick 释放待清理占位资源并推进占位逻辑
	@Inject(method = "tick", at = @At("HEAD"))
	private void nls$tick(final CallbackInfo ci) {
		PlaceholderWorld.releaseAll();
		NoLoadingScreen.tickPlaceholder();
	}

	// 加载或占位期间暂停主菜单背景音乐更新
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager;tick()V"))
	private void nls$pauseMenuMusicWhileLoading(final MusicManager musicManager, final Operation<Void> original) {
		if (!NoLoadingScreen.isLoading() && !PlaceholderWorld.active()) {
			original.call(musicManager);
		}
	}

	// 计量客户端任务队列执行预算并在 finally 归位
	@WrapOperation(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runAllTasks()V")
	)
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
			// 重置任务排空标记并结算时间预算
			this.nls$drainingTasks = false;
			LoadingWork.CLIENT_TASKS.end();
		}
	}

	// 加载任务帧预算耗尽时让出队列，避免阻塞渲染
	@ModifyReturnValue(method = "shouldRun", at = @At("RETURN"))
	private boolean nls$yieldLoadingTasks(final boolean original) {
		return original && !(this.nls$drainingTasks && LoadingWork.CLIENT_TASKS.exhausted());
	}

	// 统计客户端 tick 耗时
	@WrapOperation(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;tick()V")
	)
	private void nls$measureClientTick(final Minecraft minecraft, final Operation<Void> original) {
		long timing = LoadingWork.startTiming();
		try {
			original.call(minecraft);
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.CLIENT_TICK, timing);
		}
	}

	// 占位阶段按游戏内帧率上限读取帧率限制
	@WrapOperation(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getFramerateLimit()I")
	)
	private int nls$placeholderFrameLimit(final Minecraft minecraft, final Operation<Integer> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			int limit = original.call(minecraft);
			LoadingWork.frameLimit(limit);
			return limit;
		} finally {
			// 恢复真实世界字段
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 占位加载期间按 Esc 打开自定义加载暂停界面
	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void nls$pauseLoading(final boolean suppressPauseMenu, final CallbackInfo ci) {
		if (NoLoadingScreen.openLoadingPauseScreen()) ci.cancel();
	}

	// 占位阶段路由至安全按键处理，避免未就绪玩家触发原版操作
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

	// 占位期间绑定虚拟玩家响应鼠标环顾
	@Redirect(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V")
	)
	private void nls$mouseLook(final MouseHandler mouseHandler) {
		if (PlaceholderWorld.bind()) {
			try {
				mouseHandler.handleAccumulatedMovement();
			} finally {
				// 恢复真实世界字段
				PlaceholderWorld.unbind();
			}
			return;
		}
		mouseHandler.handleAccumulatedMovement();
	}

	// 单人启动服务端期间提前放行主循环，避免界面卡死
	@Redirect(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isReady()Z")
	)
	private boolean nls$dontFreezeWhileServerBoots(final IntegratedServer server) {
		return NoLoadingScreen.acceleratesSingleplayerWorld() || server.isReady();
	}

	// 包裹单人开服等待循环并管理等待时钟生命周期
	@WrapMethod(method = "doWorldLoad")
	private void nls$bootWaitClock(
		final LevelStorageAccess access,
		final PackRepository packs,
		final WorldStem stem,
		final boolean newWorld,
		final Operation<Void> original
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		if (!NoLoadingScreen.acceleratesSingleplayerWorld()) {
			original.call(access, packs, stem, newWorld);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			original.call(access, packs, stem, newWorld);
		} finally {
			// 确保异常与退出时结束屏幕 tick 与等待循环
			LoadingWaitLoop.endScreenTick((Minecraft) (Object) this);
			LoadingWaitLoop.end();
		}
	}

	// 在 LevelLoadingScreen.tick 前暴露当前屏幕给等待循环
	@Inject(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/LevelLoadingScreen;tick()V", shift = At.Shift.BEFORE)
	)
	private void nls$bootScreenTick(final CallbackInfo ci, @Local final LevelLoadingScreen screen) {
		if (NoLoadingScreen.acceleratesSingleplayerWorld()) LoadingWaitLoop.beginScreenTick((Minecraft) (Object) this, screen);
	}

	// 接管单人开服等待循环中的单帧渲染调度
	@Redirect(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$bootWaitFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		LoadingWaitLoop.endScreenTick(minecraft);
		if (LoadingWaitLoop.active() && PlaceholderWorld.active()) LoadingWaitLoop.frame(minecraft);
		else WaitFrame.draw(minecraft, advanceGameTime);
	}

	// 空世界准备阶段跳过多余断连，保留已预备的占位场景
	@WrapOperation(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;disconnect()V")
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

	// 启动集成服务端前初始化新建世界预览
	@Inject(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;spin(Ljava/util/function/Function;)Lnet/minecraft/server/MinecraftServer;")
	)
	private void nls$beginCreationPreview(
		final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final boolean newWorld, final CallbackInfo ci
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		NoLoadingScreen.beginNewWorldPreview(stem);
	}

	// 单人加载屏幕挂载时同步 WorldStem 启动占位加载
	@WrapOperation(
		method = "doWorldLoad",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"
		)
	)
	private void nls$singleplayerLoadStarted(
		final Minecraft gui,
		final Screen screen,
		final Operation<Void> original,
		final LevelStorageAccess access,
		final PackRepository packs,
		final WorldStem stem,
		final boolean newWorld
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		NoLoadingScreen.onSingleplayerLoadStartWithStem(stem, (LevelLoadingScreen) screen);
		original.call(gui, screen);
	}

	// 记录客户端世界清理开始
	@Inject(method = "clearClientLevel", at = @At("HEAD"))
	private void nls$clearLevelStart(final Screen screen, final CallbackInfo ci) {
		NoLoadingScreen.onClientLevelClearing(screen);
		NoLoadingScreen.markTimeline("Client world teardown started");
	}

	// 记录客户端世界清理完成
	@Inject(method = "clearClientLevel", at = @At("RETURN"))
	private void nls$clearLevelEnd(final Screen screen, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world teardown completed");
	}

	// 记录新客户端世界装配开始
	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$setLevelStart(
		final ClientLevel level, final ReceivingLevelScreen.Reason reason, final CallbackInfo ci
	) {
		NoLoadingScreen.onLevelTornDown();
		NoLoadingScreen.markTimeline("Client world assembly started");
	}

	// 记录新客户端世界装配完成
	@Inject(method = "setLevel", at = @At("RETURN"))
	private void nls$setLevelEnd(
		final ClientLevel level, final ReceivingLevelScreen.Reason reason, final CallbackInfo ci
	) {
		NoLoadingScreen.markTimeline("Client world assembly completed");
	}
}
