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
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import io.github.bingkkni.noloadingscreen.core.platform.WaitFrame;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.sounds.MusicManager;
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
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.1 Minecraft 生命周期钩子：管理启动预热、任务预算、输入与单人加载循环。 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow @Final private CompletableFuture<?> profileFuture;
	@Shadow private @Nullable Connection pendingConnection;
	@Unique private boolean nls$drainingTasks;

	// 加速加载时跳过多余强制帧绘制，直接返回或走统一等待帧
	@Redirect(method = "setScreenAndShow", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"))
	private void nls$skipForcedFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		Screen screen = ClientUi.screen(minecraft);
		if (NoLoadingScreen.acceleratesLoading()
			&& ((screen == null && (minecraft.level != null || PlaceholderWorld.active()))
				|| screen instanceof LevelLoadingScreen
				|| screen instanceof ServerReconfigScreen)) {
			return;
		}
		WaitFrame.draw(minecraft, advanceGameTime);
	}

	// 启动完成时后台预热类、本地皮肤与占位注册表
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

	// 场景接管期间清世界不清空渲染引擎，仅停止音效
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

	// 每刻回收延迟释放的占位资源并推进占位逻辑
	@Inject(method = "tick", at = @At("HEAD"))
	private void nls$tick(final CallbackInfo ci) {
		PlaceholderWorld.releaseAll();
		NoLoadingScreen.tickPlaceholder();
	}

	// 加载或占位期间暂停菜单背景音乐，避免误播主菜单曲目
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager;tick()V"))
	private void nls$pauseMenuMusicWhileLoading(final MusicManager musicManager, final Operation<Void> original) {
		if (!NoLoadingScreen.isLoading() && !PlaceholderWorld.active()) {
			original.call(musicManager);
		}
	}

	// 限制客户端任务排空帧预算并在 finally 恢复标记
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
			// 无论任务是否抛错均复位排空标志与预算计时
			this.nls$drainingTasks = false;
			LoadingWork.CLIENT_TASKS.end();
		}
	}

	// 客户端任务预算耗尽时让出主线程给下一渲染帧
	@ModifyReturnValue(method = "shouldRun", at = @At("RETURN"))
	private boolean nls$yieldLoadingTasks(final boolean original) {
		return original && !(this.nls$drainingTasks && LoadingWork.CLIENT_TASKS.exhausted());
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

	// 加载期按暂停键打开精简加载暂停菜单
	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void nls$pauseLoading(final boolean suppressPauseMenu, final CallbackInfo ci) {
		if (NoLoadingScreen.openLoadingPauseScreen()) ci.cancel();
	}

	// 占位世界仅放行安全热键，无玩家时跳过原版按键处理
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

	// 占位期处理鼠标累计视角移动前临时绑定世界并在 finally 解绑
	@Redirect(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V")
	)
	private void nls$mouseLook(final MouseHandler mouseHandler) {
		if (PlaceholderWorld.bind()) {
			try {
				mouseHandler.handleAccumulatedMovement();
			} finally {
				// 视角应用完成后立即解除占位绑定
				PlaceholderWorld.unbind();
			}
			return;
		}
		mouseHandler.handleAccumulatedMovement();
	}

	// 允许提前本地连接时不等集成服务端就绪，避免阻塞主线程
	@Redirect(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isReady()Z")
	)
	private boolean nls$dontFreezeWhileServerBoots(final IntegratedServer server) {
		return (NoLoadingScreen.acceleratesSingleplayerWorld() && LoaderServices.allowsEarlyLocalConnection()) || server.isReady();
	}

	// 包裹单人加载主流程，维护等待循环时钟并在 finally 收尾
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
			// 退出加载循环时清理界面 tick 与等待态
			LoadingWaitLoop.endScreenTick((Minecraft) (Object) this);
			LoadingWaitLoop.end();
		}
	}

	// 加载界面 tick 前开启等待态上下文，供叠层持续驱动
	@Inject(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/LevelLoadingScreen;tick()V", shift = At.Shift.BEFORE)
	)
	private void nls$bootScreenTick(final CallbackInfo ci, @Local final LevelLoadingScreen screen) {
		if (NoLoadingScreen.acceleratesSingleplayerWorld()) LoadingWaitLoop.beginScreenTick((Minecraft) (Object) this, screen);
	}

	// 单人启动等待期按占位状态走交互等待帧或普通等待帧
	@Redirect(method = "doWorldLoad", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"))
	private void nls$bootWaitFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		LoadingWaitLoop.endScreenTick(minecraft);
		if (LoadingWaitLoop.active() && PlaceholderWorld.active()) LoadingWaitLoop.frame(minecraft);
		else WaitFrame.draw(minecraft, advanceGameTime);
	}

	// 准备新世界且当前无活世界/连接时跳过进度清场，保留已准备场景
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

	// 启动集成服务端线程前开启新建世界预览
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

	// 单人挂载 LevelLoadingScreen 时绑定 WorldStem 信息
	@WrapOperation(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$singleplayerLoadStarted(
		final Minecraft gui, final Screen screen, final Operation<Void> original,
		final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final Optional<GameRules> rules, final boolean newWorld
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		NoLoadingScreen.onSingleplayerLoadStartWithStem(stem, (LevelLoadingScreen) screen);
		original.call(gui, screen);
	}

	// 记录客户端世界拆卸开始
	@Inject(method = "clearClientLevel", at = @At("HEAD"))
	private void nls$clearLevelStart(final Screen screen, final CallbackInfo ci) {
		NoLoadingScreen.onClientLevelClearing(screen);
		NoLoadingScreen.markTimeline("Client world teardown started");
	}

	// 记录客户端世界拆卸完成
	@Inject(method = "clearClientLevel", at = @At("RETURN"))
	private void nls$clearLevelEnd(final Screen screen, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world teardown completed");
	}

	// 记录新客户端世界装配开始
	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$setLevelStart(final ClientLevel level, final CallbackInfo ci) {
		NoLoadingScreen.onLevelTornDown(level);
		NoLoadingScreen.markTimeline("Client world assembly started");
	}

	// 记录新客户端世界装配完成
	@Inject(method = "setLevel", at = @At("RETURN"))
	private void nls$setLevelEnd(final ClientLevel level, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world assembly completed");
	}
}
